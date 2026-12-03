"""
DirectLLM 服务入口模块
====================

职责：
  1. 加载日志配置
  2. 组装依赖注入容器（DB / HTTP / LLM / RAG / NLP / 模板）
  3. 创建 FastAPI 应用并挂载中间件、生命周期、可观测性
  4. 注册业务路由（流式对话 / 健康检查）
  5. 提供编程式启动入口（uvicorn）

调用链路：
  main.py  →  direct_llm.py  →  llm / api / nlp / store / utils
"""

# ═══════════════════════════════════════════════════════════════════════════════════
# 导入 — 分组：标准库 → 第三方 → 内部模块
# ═══════════════════════════════════════════════════════════════════════════════════

# ── 标准库 ────────────────────────────────────────────────────────────────────────
import json
import logging.config
import sys
import time
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from json import dumps
from logging import Logger, getLogger
from os import getenv
from pathlib import Path
from typing import cast

# ── 第三方 ────────────────────────────────────────────────────────────────────────
from fastapi import Depends, FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from jinja2 import Environment, FileSystemLoader
from punq import Container, Scope
from sqlalchemy import URL
from sqlalchemy.ext.asyncio import AsyncEngine, create_async_engine
from starlette.responses import StreamingResponse
from yaml import safe_load

# ── 内部模块 ──────────────────────────────────────────────────────────────────────
from shared.runtime_env import assert_auth_config, load_env_files, resolve_runtime_env
from .api import KnowledgeRetriever, LangFlowClient
from .auth import enforce_auth
from .direct_llm import DirectLLM
from .entity import ChatRequest, Chat, AgentData
from .entity.env import Env
from .llm import LlmRepository
from .nlp import Nlp, RapidfuzzNlp
from .store import DbMessageStore, MessageStore
from .utils import HttpClient


# 标记类 — 仅用于 punq IoC 容器区分 SQLite（gateway data/dev.db.llm_configs）
# 和 AsyncEngine（PG datacognis，存 chat_msg/chat_log）。
class LlmConfigEngine:  # noqa: D401 — marker class, no behavior
    """LlmConfig 仓储的数据库引擎（指向 gateway 共享的 SQLite）。"""


def _safe_dump(obj) -> str:
    """model_dump_json() that tolerates None and other non-pydantic values."""
    if obj is None:
        return ''
    try:
        return obj.model_dump_json()
    except Exception:
        return repr(obj)


BASE_DIR = Path(__file__).resolve().parent.parent.parent  # 项目根目录


# ═══════════════════════════════════════════════════════════════════════════════════
# 0. 环境文件 — 按运行环境加载对应 .env
# ═══════════════════════════════════════════════════════════════════════════════════

#: 解析出来的运行环境（prod/dev）—— 启动自检用它判断「是不是生产口径」。
_RUNTIME_ENV = 'dev'


def _load_env_file() -> str:
    """解析运行环境并加载对应的 .env 文件，返回加载的文件名。

    映射关系：
      prod  →  .env      （生产环境）
      dev   →  .env.dev  （开发环境）

    规则（与统一网关同一份实现，见 shared/runtime_env.py）：
      - AGENTICORCHA_RUNTIME_ENV=prod/dev → 权威来源（systemd unit 里写死）
      - DIRECTLLM_RUNTIME_ENV=prod/dev   → 旧变量名，保留兼容
      - sys.argv[1] 传入 'prod' 或 'dev' → 次选
      - 无参数                          → 默认 .env.dev

    以前只认 argv[1]，而生产启动命令是 `python -m uvicorn workflow.direct_llm.main:app`
    （argv[1] == '-m'）⇒ 永远回落 .env.dev ⇒ 生产那份 .env 一直没生效。
    """
    global _RUNTIME_ENV

    resolved = resolve_runtime_env(sys.argv, legacy_env_var='DIRECTLLM_RUNTIME_ENV')
    _RUNTIME_ENV = resolved
    env_file_path = load_env_files(resolved, BASE_DIR)
    return env_file_path.name


# ═══════════════════════════════════════════════════════════════════════════════════
# 1. 日志初始化
# ═══════════════════════════════════════════════════════════════════════════════════

def _setup_logging(config_path: str = 'logger.yaml') -> Logger:
    """加载 YAML 日志配置（JSON 格式输出至文件 + 控制台），返回模块级 logger。"""
    with open(BASE_DIR / config_path, 'rt') as f:
        config = safe_load(f.read())
        logging.config.dictConfig(config)
    return getLogger(__name__)


# ═══════════════════════════════════════════════════════════════════════════════════
# 2. 依赖注入容器 — 按职责分组注册所有单例
# ═══════════════════════════════════════════════════════════════════════════════════

def _build_container() -> Container:
    """
    组装 IoC 容器，按注册顺序分为四组：

      - 基础设施：Logger / HttpClient / AsyncEngine
      - 数据  层：MessageStore
      - 业务  层：LangFlowClient / KnowledgeRetriever / LlmRepository / Nlp
      - 应用  层：Jinja2 Environment / DirectLLM
    """
    c = Container()

    # ── 基础设施 ──────────────────────────────────────────────────────────────

    c.register(Logger, instance=getLogger(__name__), scope=Scope.singleton)

    c.register(HttpClient,
               factory=lambda: HttpClient(
                   float(getenv('http.timeout')),
                   c.resolve(Logger),
               ),
               scope=Scope.singleton)

    # 生产的 MySQL（mysql-master56.nxin.com:8104）在 ECS 上连不通，
    # 而 asyncmy 默认 connect_timeout=10s —— 一次聊天有 load_chat / save_chat /
    # add_chat_log 三次 DB 操作，等于白等 30s 才拿到回答。
    # 这里把连接超时压到 3s：DB 不可用时快速失败，store 层吞掉异常降级，不阻塞 SSE。
    _driver = getenv('db.driver', '')
    _connect_args: dict = {}
    if _driver.startswith(('mysql', 'postgresql')):
        # ECS PG 用 RDS 阿里云, asyncpg 默认会查 ~/.postgresql/postgresql.key
        # 导致 PermissionError; 显式关闭客户端 SSL, 让 PG 自己处理 (密码已 TLS 加密)。
        if getenv('db.ssl', 'false').lower() == 'false':
            _connect_args['ssl'] = False
        _connect_args['connect_timeout' if _driver.startswith('mysql') else 'timeout'] = \
            int(getenv('db.connect_timeout', '3'))

    c.register(AsyncEngine,
               instance=create_async_engine(
                   URL.create(
                       drivername=getenv('db.driver'),
                       username=getenv('db.user'),
                       password=getenv('db.password'),
                       host=getenv('db.host'),
                       port=int(getenv('db.port')),
                       database=getenv('db.database'),
                   ),
                   pool_pre_ping=True,
                   pool_recycle=3600,
                   # 调大:单 uvicorn 进程,5 个连接在并发用户下成为瓶颈,
                   # chat_log save + chat_msg save + load_chat 都争同一池。
                   # 20 够 4-5 个并发聊天会话各占 4 个连接 (1 读 + 3 写)。
                   pool_size=20,
                   max_overflow=10,
                   pool_timeout=10,
                   connect_args=_connect_args,
               ),
               scope=Scope.singleton)

    # ── 数据层 ────────────────────────────────────────────────────────────────

    c.register(MessageStore, DbMessageStore, scope=Scope.singleton)

    # ── 业务层 ────────────────────────────────────────────────────────────────

    c.register(LangFlowClient,
               factory=lambda: LangFlowClient(
                   getenv('langflow.host'),
                   c.resolve(HttpClient),
                   c.resolve(Logger),
               ),
               scope=Scope.singleton)

    c.register(LlmRepository)

    # ── LlmConfigEngine：与 gateway 共享 data/dev.db.llm_configs ──────────────
    # 路径优先级：
    #   1) env LLM_DB_PATH — ECS 上指向 /opt/orcha/data/dev.db
    #   2) 相对仓库根 — 本地开发 (BASE_DIR / 'data' / 'dev.db')
    llm_db_path = getenv('LLM_DB_PATH') or str(BASE_DIR / 'data' / 'dev.db')
    c.register(LlmConfigEngine,
               instance=create_async_engine(
                   f'sqlite+aiosqlite:///{llm_db_path}',
                   pool_pre_ping=True,
                   pool_recycle=3600,
                   connect_args={'check_same_thread': False},
               ),
               scope=Scope.singleton)
    # LlmRepository 用 LlmConfigEngine 而非主 AsyncEngine（PG），因此显式 factory：
    c.register(LlmRepository,
               factory=lambda: LlmRepository(c.resolve(LlmConfigEngine)),
               scope=Scope.singleton)

    c.register(KnowledgeRetriever,
               factory=lambda: KnowledgeRetriever(
                   getenv('knowledge.host'),
                   getenv('ragflow.host'),
                   getenv('ragflow.api_key'),
                   getenv('zsk_knowledge.host'),
                   getenv('zsk_knowledge.api_key'),
                   c.resolve(HttpClient),
               ),
               scope=Scope.singleton)

    c.register(Nlp, RapidfuzzNlp, scope=Scope.singleton)

    # ── 应用层 ────────────────────────────────────────────────────────────────

    c.register(Environment,
               instance=Environment(
                   loader=FileSystemLoader(str(Path(__file__).resolve().parent / 'templates')),
                   enable_async=True,
                   trim_blocks=True,
                   lstrip_blocks=True,
               ),
               scope=Scope.singleton)

    c.register(DirectLLM, scope=Scope.singleton)

    return c


# ═══════════════════════════════════════════════════════════════════════════════════
# 3. 可观测性 — Prometheus 指标 + OpenTelemetry 链路追踪
# ═══════════════════════════════════════════════════════════════════════════════════

def _setup_monitoring(app: FastAPI, logger: Logger) -> None:
    """挂载 Prometheus /metrics 端点和 OpenTelemetry 自动埋点。

    均为可选依赖：未安装时仅打 warning 日志，不影响服务启动。
    """
    # Prometheus：自动采集 QPS / 延迟直方图 / 错误率，暴露于 GET /metrics
    try:
        from prometheus_fastapi_instrumentator import Instrumentator
        Instrumentator().instrument(app).expose(app)
        logger.info('Prometheus 指标监控已启用 → /metrics')
    except ImportError:
        logger.warning('prometheus-fastapi-instrumentator 未安装，跳过 Prometheus 监控')

    # OpenTelemetry：通过 OTEL_SERVICE_NAME / OTEL_EXPORTER_OTLP_ENDPOINT 环境变量控制
    try:
        from opentelemetry.instrumentation.fastapi import FastAPIInstrumentor
        FastAPIInstrumentor.instrument_app(app)
        logger.info('OpenTelemetry 链路追踪已启用')
    except ImportError:
        logger.warning('opentelemetry-instrumentation-fastapi 未安装，跳过链路追踪')


# ═══════════════════════════════════════════════════════════════════════════════════
# 4. 生命周期事件 — 启动 / 关闭时的收尾工作
# ═══════════════════════════════════════════════════════════════════════════════════

# ── 模块级全局引用（在 main 组装流程中延迟赋值） ─────────────────────────────────
_container: Container | None = None   # 供生命周期事件和路由获取依赖
_logger: Logger | None = None


@asynccontextmanager
async def _lifespan(app: FastAPI) -> AsyncIterator[None]:
    """FastAPI lifespan 事件处理：启动时记录信息，关闭时释放资源。"""
    _logger.info('DirectLLM 服务启动中... PID=%s', __import__('os').getpid())
    yield
    _logger.info('DirectLLM 服务正在关闭...')
    try:
        engine = cast(AsyncEngine, _container.resolve(AsyncEngine))
        await engine.dispose()
        _logger.info('数据库连接池已释放')
    except Exception:
        pass
    _logger.info('DirectLLM 服务已关闭')


# ═══════════════════════════════════════════════════════════════════════════════════
# 5. 创建 FastAPI 应用 + 挂载中间件
# ═══════════════════════════════════════════════════════════════════════════════════

def _create_app() -> FastAPI:
    """创建 FastAPI 实例并挂载 CORS 中间件。"""
    app = FastAPI(
        title='DirectLLM',
        docs_url=None,          # 生产环境关闭 Swagger 文档
        redoc_url=None,
        debug=getenv('debug', 'true').lower() == 'true',
        lifespan=_lifespan,
    )

    origins = [
        "https://serverless.t.nxin.com",
        "https://serverless.nxin.com",
        "https://r.nxin.com",
        "https://r.t.nxin.com",
        "https://liveui.nxin.com",
        "https://liveui.t.nxin.com",
        "https://liveui.nxin.com:8081",
        "https://liveui.t.nxin.com:8081",
    ]

    app.add_middleware(
        CORSMiddleware,
        allow_origins=origins,  # 允许的源
        allow_credentials=True,
        allow_methods=['*'],
        allow_headers=['*'],
    )

    return app


app = _create_app()


# ═══════════════════════════════════════════════════════════════════════════════════
# 6. 路由 — 健康检查 + 业务接口
# ═══════════════════════════════════════════════════════════════════════════════════


@app.get('/health', summary='健康检查')
async def health_check():
    """轻量级健康探测端点，供 K8s / LB 做 liveness / readiness probe。"""
    return {
        'status': 'ok',
        'service': 'DirectLLM',
        'timestamp': int(time.time()),
    }


@app.post('/fast_direct_llm', summary='流式应答通道', dependencies=[Depends(enforce_auth)])
async def fast_channel_v2(raw_request: Request):
    """核心业务路由：接收多轮对话请求，返回 SSE 流式响应。

    流程：
      1. 校验内部令牌（AUTH_REQUIRED=true 时强制 X-Internal-Token）
      2. 解析原始 body（既支持完整 ChatRequest，也兼容简化的 ``{message: ...}``）
      3. 兜底填充 ``env`` / ``agent_data`` / ``user_chats``，避免下游裸取字段时崩
      4. 记录请求日志（含 conversation_id / env / agent_data / user_chats 数量）
      5. 构造 StreamingResponse，设置 SSE 相关响应头
    """
    channel = cast(DirectLLM, _container.resolve(DirectLLM))

    raw_body = await raw_request.body()
    try:
        payload = json.loads(raw_body) if raw_body else {}
    except json.JSONDecodeError:
        payload = {}

    if not isinstance(payload, dict):
        payload = {}

    try:
        request = ChatRequest.model_validate(payload)
    except Exception as exc:
        _logger.warning('fast_direct_llm 收到非法请求体: %s', exc)

        async def _invalid_body_iter() -> AsyncIterator[bytes]:
            err_frame = json.dumps(
                {'type': 'error', 'code': 'invalid_request', 'message': str(exc)},
                ensure_ascii=False,
            )
            yield f'data: {err_frame}\n\n'.encode('utf-8')

        return StreamingResponse(_invalid_body_iter(), media_type='text/event-stream')

    # ── 兜底填充：下游 (direct_llm.chat) 假设 env/agent_data/user_chats[0] 非 None ──
    if request.env is None:
        request.env = Env()
    if request.agent_data is None:
        request.agent_data = AgentData()

    if not request.user_chats:
        # 兼容简化调用：顶层 ``message`` / ``content`` 字段视为用户输入
        text = (
            payload.get('message')
            or payload.get('content')
            or payload.get('query')
            or ''
        ).strip()
        if text:
            request.user_chats = [Chat(role='user', content=text)]
        else:
            _logger.warning('fast_direct_llm 缺少 user_chats / message 字段')

            async def _empty_input_iter() -> AsyncIterator[bytes]:
                err_frame = json.dumps(
                    {
                        'type': 'error',
                        'code': 'missing_user_input',
                        'message': '请求体缺少 user_chats 或顶层 message 字段',
                    },
                    ensure_ascii=False,
                )
                yield f'data: {err_frame}\n\n'.encode('utf-8')

            return StreamingResponse(_empty_input_iter(), media_type='text/event-stream')

    _logger.info(
        '聊天请求:[conversation_id:%s, env:%s, agent_data:%s, user_chats_count:%d]',
        request.conversation_id,
        _safe_dump(request.env),
        _safe_dump(request.agent_data),
        len(request.user_chats or []),
    )

    resp = StreamingResponse(channel.chat(request), media_type='text/event-stream')
    resp.headers['Cache-control'] = 'no-cache'
    resp.headers['Connection'] = 'keep-alive'
    resp.headers['X-Accel-Buffering'] = 'no'
    resp.headers['Content-Type'] = 'text/event-stream; charset=utf-8'
    return resp


# ═══════════════════════════════════════════════════════════════════════════════════
# 7. 组装入口 — 拼接所有步骤，产生可运行的 app
# ═══════════════════════════════════════════════════════════════════════════════════

def bootstrap() -> FastAPI:
    """
    一站式启动流水线：

        env → logging → 鉴权自检 → DI container → monitoring → lifecycle → routes

    返回配置完毕的 FastAPI 应用实例。
    """
    global _container, _logger

    # Step 0: 根据运行环境加载对应 .env 文件
    _env_file = _load_env_file()

    # Step 1: 日志
    _logger = _setup_logging()
    _logger.info('已加载环境配置文件: %s', _env_file)

    # Step 2: 鉴权自检 —— 必须在建 DB 引擎之前、端口打开之前。
    # 配置非法 ⇒ RuntimeError ⇒ 进程在模块导入期就退出 ⇒ 端口从未打开。
    assert_auth_config(
        runtime_env=_RUNTIME_ENV,
        token_env_names=('AGENTICORCHA_FIP_API_TOKEN',),
        service_label='direct_llm',
        log=_logger,
    )

    # Step 3: 依赖注入容器
    _container = _build_container()
    _logger = cast(Logger, _container.resolve(Logger))   # 替换为容器托管的 logger

    # Step 4: 可观测性
    _setup_monitoring(app, _logger)

    _logger.info('DirectLLM 初始化完成')
    return app


# 模块加载时立即执行组装流水线
bootstrap()


# ═══════════════════════════════════════════════════════════════════════════════════
# 8. 编程式启动入口（python main.py）
# ═══════════════════════════════════════════════════════════════════════════════════

if __name__ == '__main__':
    import uvicorn

    host = getenv('server.host', '0.0.0.0')
    port = int(getenv('server.port', '7998'))
    workers = int(getenv('server.workers', '1'))
    reload = getenv('server.reload', 'false').lower() == 'true'

    _logger.info('启动 uvicorn: host=%s, port=%d, workers=%d, reload=%s',
                 host, port, workers, reload)

    uvicorn.run(
        'workflow.direct_llm.main:app',
        host=host,
        port=port,
        workers=workers,
        reload=reload,
        log_level='info',
        access_log=True,
    )
