"""Front gateway that buffers requests while the agent service restarts."""

from __future__ import annotations

import asyncio
import base64
import json
import logging
import os
import secrets
import shlex
import uuid
from contextlib import suppress
from dataclasses import dataclass
from enum import Enum
from typing import Any, Protocol

import httpx
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse, Response, StreamingResponse

from .gateway_logging import configure_gateway_logging

configure_gateway_logging()
logger = logging.getLogger("gateway_proxy")

AGENT_BASE_URL_ENV = "AGENT_BASE_URL"
REDIS_URL_ENV = "REDIS_URL"
INTERNAL_ADMIN_TOKEN_ENV = "AGENTICORCHA_INTERNAL_ADMIN_TOKEN"
GATEWAY_MAX_WAIT_SECONDS_ENV = "AGENTICORCHA_GATEWAY_MAX_WAIT_SECONDS"
AGENT_DRAIN_TIMEOUT_SECONDS_ENV = "AGENTICORCHA_AGENT_DRAIN_TIMEOUT_SECONDS"
AGENT_HEALTH_TIMEOUT_SECONDS_ENV = "AGENTICORCHA_AGENT_HEALTH_TIMEOUT_SECONDS"
RESTART_COMMAND_ENV = "AGENTICORCHA_RESTART_COMMAND"
DOCKER_COMPOSE_DIR_ENV = "AGENTICORCHA_DOCKER_COMPOSE_DIR"
DOCKER_COMPOSE_SERVICE_ENV = "AGENTICORCHA_DOCKER_COMPOSE_SERVICE"
DOCKER_SOCKET_ENV = "AGENTICORCHA_DOCKER_SOCKET"
DOCKER_CONTAINER_NAME_ENV = "AGENTICORCHA_DOCKER_CONTAINER_NAME"

DEFAULT_GATEWAY_MAX_WAIT_SECONDS = 300.0
DEFAULT_AGENT_DRAIN_TIMEOUT_SECONDS = 120.0
DEFAULT_AGENT_HEALTH_TIMEOUT_SECONDS = 120.0
DEFAULT_DOCKER_COMPOSE_SERVICE = "agent"
DEFAULT_DOCKER_SOCKET = "/var/run/docker.sock"
DEFAULT_DOCKER_CONTAINER_NAME = "agenticorcha_agent"

HOP_BY_HOP_HEADERS = {
    "connection",
    "keep-alive",
    "proxy-authenticate",
    "proxy-authorization",
    "te",
    "trailer",
    "transfer-encoding",
    "upgrade",
}
REQUEST_HEADER_BLOCKLIST = HOP_BY_HOP_HEADERS | {"host", "content-length"}
RESPONSE_HEADER_BLOCKLIST = HOP_BY_HOP_HEADERS | {"content-encoding", "content-length"}


class GatewayMode(str, Enum):
    RUNNING = "running"
    PAUSING = "pausing"


class RequestState(str, Enum):
    WAITING = "waiting"
    PROXYING = "proxying"


@dataclass(frozen=True)
class ActiveRequest:
    request_id: str
    method: str
    path: str
    session_id: str | None
    state: RequestState


@dataclass(frozen=True)
class BufferedRequest:
    request_id: str
    method: str
    path: str
    query_string: str
    headers: dict[str, str]
    body_b64: str

    @property
    def body(self) -> bytes:
        return base64.b64decode(self.body_b64.encode("ascii"))

    @property
    def cache_key(self) -> str:
        return json.dumps(self.to_json(), ensure_ascii=False, sort_keys=True)

    @classmethod
    async def from_request(cls, request: Request, path: str) -> BufferedRequest:
        body = await request.body()
        return cls(
            request_id=str(uuid.uuid4()),
            method=request.method,
            path="/" + path.lstrip("/"),
            query_string=request.url.query,
            headers=_forward_request_headers(request.headers),
            body_b64=base64.b64encode(body).decode("ascii"),
        )

    @classmethod
    def from_json(cls, data: dict[str, Any]) -> BufferedRequest:
        return cls(
            request_id=str(data["request_id"]),
            method=str(data["method"]),
            path=str(data["path"]),
            query_string=str(data.get("query_string") or ""),
            headers={str(k): str(v) for k, v in dict(data.get("headers") or {}).items()},
            body_b64=str(data.get("body_b64") or ""),
        )

    def to_json(self) -> dict[str, Any]:
        return {
            "request_id": self.request_id,
            "method": self.method,
            "path": self.path,
            "query_string": self.query_string,
            "headers": dict(self.headers),
            "body_b64": self.body_b64,
        }


class RequestQueue(Protocol):
    async def push(self, request: BufferedRequest) -> None: ...

    async def peek_id(self) -> str | None: ...

    async def pop_if_match(self, request_id: str) -> bool: ...

    async def remove(self, request: BufferedRequest) -> None: ...

    async def length(self) -> int: ...

    async def list_all(self) -> list[BufferedRequest]: ...


class RedisRequestQueue:
    """Redis-backed FIFO queue for buffered requests."""

    def __init__(self, redis_client: Any, *, key: str = "gateway:buffered_requests") -> None:
        self._redis = redis_client
        self._key = key

    async def push(self, request: BufferedRequest) -> None:
        await self._redis.rpush(self._key, request.cache_key)

    async def peek_id(self) -> str | None:
        raw = await self._redis.lindex(self._key, 0)
        if raw is None:
            return None
        if isinstance(raw, bytes):
            raw = raw.decode("utf-8")
        return BufferedRequest.from_json(json.loads(raw)).request_id

    async def pop_if_match(self, request_id: str) -> bool:
        raw = await self._redis.lindex(self._key, 0)
        if raw is None:
            return False
        if isinstance(raw, bytes):
            raw = raw.decode("utf-8")
        queued = BufferedRequest.from_json(json.loads(raw))
        if queued.request_id != request_id:
            return False
        await self._redis.lpop(self._key)
        return True

    async def remove(self, request: BufferedRequest) -> None:
        await self._redis.lrem(self._key, 0, request.cache_key)

    async def length(self) -> int:
        return int(await self._redis.llen(self._key))

    async def list_all(self) -> list[BufferedRequest]:
        raw_items = await self._redis.lrange(self._key, 0, -1)
        requests: list[BufferedRequest] = []
        for raw in raw_items:
            if isinstance(raw, bytes):
                raw = raw.decode("utf-8")
            requests.append(BufferedRequest.from_json(json.loads(raw)))
        return requests


class InMemoryRequestQueue:
    """Test-friendly queue with the same API as RedisRequestQueue."""

    def __init__(self) -> None:
        self.items: list[BufferedRequest] = []

    async def push(self, request: BufferedRequest) -> None:
        self.items.append(request)

    async def peek_id(self) -> str | None:
        return self.items[0].request_id if self.items else None

    async def pop_if_match(self, request_id: str) -> bool:
        if not self.items or self.items[0].request_id != request_id:
            return False
        self.items.pop(0)
        return True

    async def remove(self, request: BufferedRequest) -> None:
        self.items = [item for item in self.items if item.request_id != request.request_id]

    async def length(self) -> int:
        return len(self.items)

    async def list_all(self) -> list[BufferedRequest]:
        return list(self.items)


def _extract_session_id(request: BufferedRequest) -> str | None:
    """Best-effort session id from chat request bodies."""
    if request.method.upper() != "POST":
        return None
    path = request.path.rstrip("/")
    try:
        body = json.loads(request.body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError, AttributeError):
        return None
    if not isinstance(body, dict):
        return None
    if path == "/api/chat":
        session_id = body.get("session_id")
        return str(session_id).strip() if session_id else None
    if path == "/api/partner/chat":
        conversation_id = body.get("conversation_id")
        return str(conversation_id).strip() if conversation_id else None
    return None


class DockerComposeRestarter:
    """Restart the agent service with Docker Engine API or a configured command."""

    async def restart(self) -> None:
        raw_command = os.environ.get(RESTART_COMMAND_ENV, "").strip()
        if raw_command:
            await self._restart_with_command(raw_command)
            return
        socket_path = os.environ.get(DOCKER_SOCKET_ENV, DEFAULT_DOCKER_SOCKET).strip()
        if os.path.exists(socket_path):
            await self._restart_with_docker_api(socket_path)
            return

        service = os.environ.get(
            DOCKER_COMPOSE_SERVICE_ENV,
            DEFAULT_DOCKER_COMPOSE_SERVICE,
        ).strip()
        await self._restart_with_command(" ".join(["docker", "compose", "restart", service]))

    async def _restart_with_command(self, raw_command: str) -> None:
        command = shlex.split(raw_command)
        cwd = os.environ.get(DOCKER_COMPOSE_DIR_ENV, "").strip() or None
        proc = await asyncio.create_subprocess_exec(
            *command,
            cwd=cwd,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        stdout, stderr = await proc.communicate()
        if proc.returncode != 0:
            detail = (stderr or stdout).decode("utf-8", errors="replace").strip()
            raise RuntimeError(f"agent restart failed: {detail or proc.returncode}")

    async def _restart_with_docker_api(self, socket_path: str) -> None:
        container_name = os.environ.get(
            DOCKER_CONTAINER_NAME_ENV,
            DEFAULT_DOCKER_CONTAINER_NAME,
        ).strip()
        transport = httpx.AsyncHTTPTransport(uds=socket_path)
        async with httpx.AsyncClient(transport=transport, timeout=60.0) as client:
            response = await client.post(
                f"http://docker/containers/{container_name}/restart",
            )
        if response.status_code not in (204, 304):
            raise RuntimeError(
                f"agent restart failed via Docker API: HTTP {response.status_code} "
                f"{response.text[:300]}"
            )


def _float_env(name: str, default: float) -> float:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    try:
        value = float(raw)
    except ValueError:
        logger.warning("Invalid %s=%r; using %s", name, raw, default)
        return default
    return max(0.1, value)


def _configured_internal_admin_token() -> str:
    return os.environ.get(INTERNAL_ADMIN_TOKEN_ENV, "").strip()


def _request_api_token(request: Request) -> str:
    authorization = request.headers.get("authorization", "").strip()
    scheme, _, value = authorization.partition(" ")
    if scheme.lower() == "bearer" and value:
        return value.strip()
    return ""


def _require_internal_admin(request: Request) -> None:
    expected = _configured_internal_admin_token()
    received = _request_api_token(request)
    if not expected or not received or not secrets.compare_digest(received, expected):
        raise HTTPException(
            status_code=401,
            detail="missing or invalid internal admin token",
            headers={"WWW-Authenticate": "Bearer"},
        )


def _forward_request_headers(headers: Any) -> dict[str, str]:
    return {
        key: value
        for key, value in headers.items()
        if key.lower() not in REQUEST_HEADER_BLOCKLIST
    }


def _forward_response_headers(headers: httpx.Headers) -> dict[str, str]:
    return {
        key: value
        for key, value in headers.items()
        if key.lower() not in RESPONSE_HEADER_BLOCKLIST
    }


def _target_url(agent_base_url: str, request: BufferedRequest) -> str:
    base = agent_base_url.rstrip("/")
    url = f"{base}{request.path}"
    if request.query_string:
        url = f"{url}?{request.query_string}"
    return url


class FrontGateway:
    def __init__(
        self,
        *,
        agent_base_url: str,
        queue: RequestQueue,
        client: httpx.AsyncClient,
        restarter: DockerComposeRestarter,
    ) -> None:
        self._agent_base_url = agent_base_url.rstrip("/")
        self._queue = queue
        self._client = client
        self._restarter = restarter
        self._mode = GatewayMode.RUNNING
        self._condition = asyncio.Condition()
        self._restart_lock = asyncio.Lock()
        self._active_lock = asyncio.Lock()
        self._active_requests: dict[str, ActiveRequest] = {}

    async def status(self) -> dict[str, str | int]:
        return {
            "mode": self._mode.value,
            "buffered_requests": await self._queue.length(),
        }

    async def observability(self) -> dict[str, object]:
        async with self._active_lock:
            active = list(self._active_requests.values())
        buffered = await self._queue.list_all()
        agent_status = await self._fetch_agent_drain_status()

        requests: list[dict[str, str | None]] = []
        seen_ids: set[str] = set()
        for item in active:
            seen_ids.add(item.request_id)
            requests.append(
                {
                    "request_id": item.request_id,
                    "method": item.method,
                    "path": item.path,
                    "session_id": item.session_id,
                    "state": item.state.value,
                }
            )
        for item in buffered:
            if item.request_id in seen_ids:
                continue
            requests.append(
                {
                    "request_id": item.request_id,
                    "method": item.method,
                    "path": item.path,
                    "session_id": _extract_session_id(item),
                    "state": RequestState.WAITING.value,
                }
            )

        session_ids = sorted(
            {
                entry["session_id"]
                for entry in requests
                if entry.get("session_id")
            }
        )
        return {
            "mode": self._mode.value,
            "restarting": self._restart_lock.locked(),
            "request_count": len(requests),
            "inflight_count": len(active),
            "buffered_count": await self._queue.length(),
            "session_ids": session_ids,
            "requests": requests,
            "agent": agent_status,
        }

    async def pause(self) -> None:
        async with self._condition:
            self._mode = GatewayMode.PAUSING
            self._condition.notify_all()

    async def resume(self) -> None:
        async with self._condition:
            self._mode = GatewayMode.RUNNING
            self._condition.notify_all()

    async def proxy_or_buffer(self, request: Request, path: str) -> Response:
        buffered = await BufferedRequest.from_request(request, path)
        await self._register_active(buffered, RequestState.PROXYING)
        # Ownership of unregister: endpoint path keeps it until return/error;
        # successful StreamingResponse transfers cleanup to body_iter so
        # observability stays accurate for the full SSE lifetime.
        owns_active = True
        try:
            if await self._should_buffer():
                await self._set_active_state(buffered.request_id, RequestState.WAITING)
                await self._queue.push(buffered)
                try:
                    await self._wait_until_turn(buffered)
                except TimeoutError:
                    await self._queue.remove(buffered)
                    async with self._condition:
                        self._condition.notify_all()
                    return JSONResponse(
                        status_code=504,
                        content={"detail": "request timed out while waiting for agent restart"},
                    )
            await self._set_active_state(buffered.request_id, RequestState.PROXYING)
            response = await self._proxy(buffered)
            owns_active = False
            return response
        finally:
            if owns_active:
                await self._unregister_active(buffered.request_id)

    async def restart_agent(self) -> dict[str, str | int | bool]:
        async with self._restart_lock:
            await self.pause()
            drain_started = False
            try:
                await self._agent_post("/api/admin/drain/start")
                drain_started = True
                drained = await self._wait_agent_drained()
                if not drained:
                    raise HTTPException(
                        status_code=504,
                        detail="agent drain timed out",
                    )
                await self._restarter.restart()
                await self._wait_agent_ready()
                await self._agent_post("/api/admin/drain/stop")
                await self.resume()
                status = await self.status()
                return {**status, "restarted": True}
            except Exception:
                logger.exception("agent restart orchestration failed")
                if drain_started:
                    with suppress(Exception):
                        await self._agent_post("/api/admin/drain/stop")
                await self.resume()
                raise

    async def _should_buffer(self) -> bool:
        async with self._condition:
            return self._mode == GatewayMode.PAUSING or await self._queue.length() > 0

    async def _wait_until_turn(self, request: BufferedRequest) -> None:
        timeout = _float_env(
            GATEWAY_MAX_WAIT_SECONDS_ENV,
            DEFAULT_GATEWAY_MAX_WAIT_SECONDS,
        )
        deadline = asyncio.get_running_loop().time() + timeout
        async with self._condition:
            while True:
                remaining = deadline - asyncio.get_running_loop().time()
                if remaining <= 0:
                    raise TimeoutError
                head_id = await self._queue.peek_id()
                if self._mode == GatewayMode.RUNNING and head_id == request.request_id:
                    if await self._queue.pop_if_match(request.request_id):
                        self._condition.notify_all()
                        return
                await asyncio.wait_for(self._condition.wait(), timeout=remaining)

    async def _proxy(self, request: BufferedRequest) -> StreamingResponse:
        upstream_request = self._client.build_request(
            request.method,
            _target_url(self._agent_base_url, request),
            headers=request.headers,
            content=request.body,
        )
        upstream_response = await self._client.send(upstream_request, stream=True)

        async def body_iter():  # type: ignore[no-untyped-def]
            try:
                async for chunk in upstream_response.aiter_bytes():
                    yield chunk
            finally:
                # Shield so client disconnect cancellation cannot skip upstream
                # close / active-request cleanup.
                with suppress(asyncio.CancelledError):
                    await asyncio.shield(upstream_response.aclose())
                with suppress(asyncio.CancelledError):
                    await asyncio.shield(self._unregister_active(request.request_id))

        return StreamingResponse(
            body_iter(),
            status_code=upstream_response.status_code,
            headers=_forward_response_headers(upstream_response.headers),
            media_type=upstream_response.headers.get("content-type"),
        )

    async def _register_active(
        self,
        request: BufferedRequest,
        state: RequestState,
    ) -> None:
        active = ActiveRequest(
            request_id=request.request_id,
            method=request.method,
            path=request.path,
            session_id=_extract_session_id(request),
            state=state,
        )
        async with self._active_lock:
            self._active_requests[request.request_id] = active

    async def _set_active_state(self, request_id: str, state: RequestState) -> None:
        async with self._active_lock:
            current = self._active_requests.get(request_id)
            if current is None:
                return
            self._active_requests[request_id] = ActiveRequest(
                request_id=current.request_id,
                method=current.method,
                path=current.path,
                session_id=current.session_id,
                state=state,
            )

    async def _unregister_active(self, request_id: str) -> None:
        async with self._active_lock:
            self._active_requests.pop(request_id, None)

    async def _fetch_agent_drain_status(self) -> dict[str, object]:
        try:
            response = await self._client.get(
                f"{self._agent_base_url}/api/admin/drain/status",
                headers=self._internal_headers(),
                timeout=5.0,
            )
            if response.status_code == 200:
                data = response.json()
                return {
                    "reachable": True,
                    "draining": bool(data.get("draining")),
                    "inflight_count": int(data.get("inflight_count") or 0),
                    "ready": bool(data.get("ready")),
                }
            return {
                "reachable": True,
                "error": f"HTTP {response.status_code}",
            }
        except httpx.HTTPError as exc:
            return {
                "reachable": False,
                "error": type(exc).__name__,
            }

    async def _agent_post(self, path: str) -> None:
        response = await self._client.post(
            f"{self._agent_base_url}{path}",
            headers=self._internal_headers(),
            timeout=30.0,
        )
        if response.status_code >= 400:
            raise HTTPException(
                status_code=502,
                detail=f"agent admin call failed {path}: HTTP {response.status_code}",
            )

    async def _wait_agent_drained(self) -> bool:
        timeout = _float_env(
            AGENT_DRAIN_TIMEOUT_SECONDS_ENV,
            DEFAULT_AGENT_DRAIN_TIMEOUT_SECONDS,
        )
        deadline = asyncio.get_running_loop().time() + timeout
        while asyncio.get_running_loop().time() < deadline:
            response = await self._client.get(
                f"{self._agent_base_url}/api/admin/drain/status",
                headers=self._internal_headers(),
                timeout=10.0,
            )
            if response.status_code == 200:
                data = response.json()
                if int(data.get("inflight_count") or 0) == 0:
                    return True
            await asyncio.sleep(1.0)
        return False

    async def _wait_agent_ready(self) -> None:
        timeout = _float_env(
            AGENT_HEALTH_TIMEOUT_SECONDS_ENV,
            DEFAULT_AGENT_HEALTH_TIMEOUT_SECONDS,
        )
        deadline = asyncio.get_running_loop().time() + timeout
        while asyncio.get_running_loop().time() < deadline:
            try:
                health = await self._client.get(
                    f"{self._agent_base_url}/healthz",
                    timeout=5.0,
                )
                ready = await self._client.get(
                    f"{self._agent_base_url}/readyz",
                    timeout=5.0,
                )
                if health.status_code == 200 and ready.status_code == 200:
                    return
            except httpx.HTTPError:
                pass
            await asyncio.sleep(1.0)
        raise HTTPException(status_code=504, detail="agent did not become ready")

    def _internal_headers(self) -> dict[str, str]:
        token = _configured_internal_admin_token()
        return {"Authorization": f"Bearer {token}"} if token else {}


async def _create_default_queue() -> RedisRequestQueue:
    from redis.asyncio import Redis

    redis_url = os.environ.get(REDIS_URL_ENV, "redis://redis:6379/0").strip()
    return RedisRequestQueue(Redis.from_url(redis_url, decode_responses=True))


def create_app(
    *,
    queue: RequestQueue | None = None,
    client: httpx.AsyncClient | None = None,
    restarter: DockerComposeRestarter | None = None,
    agent_base_url: str | None = None,
) -> FastAPI:
    app = FastAPI(title="Exec Orchestrator Front Gateway")

    @app.on_event("startup")
    async def startup() -> None:
        resolved_queue = queue or await _create_default_queue()
        resolved_client = client or httpx.AsyncClient(timeout=None)
        app.state.owns_client = client is None
        app.state.gateway = FrontGateway(
            agent_base_url=agent_base_url
            or os.environ.get(AGENT_BASE_URL_ENV, "http://agent:8080"),
            queue=resolved_queue,
            client=resolved_client,
            restarter=restarter or DockerComposeRestarter(),
        )

    @app.on_event("shutdown")
    async def shutdown() -> None:
        if getattr(app.state, "owns_client", False):
            await app.state.gateway._client.aclose()

    @app.get("/gateway/healthz")
    async def gateway_healthz() -> dict[str, bool]:
        return {"ok": True}

    @app.get("/gateway/status")
    async def gateway_status() -> dict[str, str | int]:
        return await app.state.gateway.status()

    @app.get("/gateway/observability")
    async def gateway_observability(request: Request) -> dict[str, object]:
        _require_internal_admin(request)
        return await app.state.gateway.observability()

    @app.post("/api/admin/restart-agent")
    async def restart_agent(request: Request) -> dict[str, str | int | bool]:
        _require_internal_admin(request)
        return await app.state.gateway.restart_agent()

    @app.api_route(
        "/{path:path}",
        methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"],
    )
    async def proxy(request: Request, path: str) -> Response:
        return await app.state.gateway.proxy_or_buffer(request, path)

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn

    host = os.environ.get("GATEWAY_HOST", "0.0.0.0")
    port = int(os.environ.get("GATEWAY_PORT", "8080"))
    log_level = os.environ.get("GATEWAY_LOG_LEVEL", "info").lower()
    uvicorn.run(
        "gateway_proxy:app",
        host=host,
        port=port,
        reload=False,
        log_level=log_level,
    )
