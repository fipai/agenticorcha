from __future__ import annotations
"""FIPAI Gateway - FastAPI Application"""
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from gateway.api import views as api_views
from gateway.api import auth_views
from gateway.api import product_proxy
from gateway.api import spec
from gateway.api import adapters
from gateway.api import audit
from gateway.api import triggers
from gateway.api import runs
from gateway.api import metrics
from gateway.auth_middleware import JWTAuthMiddleware
from gateway.logging_config import setup_logging, get_logger
from gateway.ratelimit import TenantRouteRateLimitMiddleware
from gateway.settings import settings

# Setup structured logging
setup_logging(level="INFO" if not settings.debug else "DEBUG")
logger = get_logger(__name__)

@asynccontextmanager
async def _app_lifespan(_: FastAPI):
    logger.info(f"{settings.app_name} started", extra={"port": settings.port})
    yield


# FastAPI App
app = FastAPI(
    title=settings.app_name,
    description="""
# FIPAI Gateway

三通道智能体路由平台：

- **通道一（direct_llm）**：简单问答，直接调用大模型
- **通道二（single_agent）**：单智能体 + 技能 + 工作流
- **通道三（multi_agent）**：多智能体协同（对接现有 FIPAI）

## 架构

```
用户请求 → Router → 根据复杂度分流
                ├─ 通道一（≤50字，无工具意图）
                ├─ 通道二（中等复杂度）
                └─ 通道三（复杂任务，多智能体）
```
    """,
    version="0.1.0",
    docs_url="/docs",
    redoc_url="/redoc",
    lifespan=_app_lifespan,
)

# CORS - 配置化允许的来源
_cors_origins = []
if settings.cors_origins:
    _cors_origins = [origin.strip() for origin in settings.cors_origins.split(",") if origin.strip()]
elif settings.debug:
    _cors_origins = [
        "http://localhost:3000",
        "http://localhost:8080",
        "http://localhost:5173",
        "http://127.0.0.1:3000",
        "http://127.0.0.1:8080",
        "http://127.0.0.1:5173",
    ]

if not _cors_origins:
    _cors_origins = [
        "https://fipai.cn",
        "https://home.fipai.cn",
    ]  # 默认允许官网 + 统一门户（Cookie SSO）

app.add_middleware(
    CORSMiddleware,
    allow_origins=_cors_origins,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.add_middleware(TenantRouteRateLimitMiddleware, requests_per_minute=240)

# JWT 认证中间件
app.add_middleware(JWTAuthMiddleware, account_api_url=settings.account_api_url)

# Include routers
# Note: triggers.router must come BEFORE api_views.router to ensure
# local trigger CRUD/invoke endpoints take precedence over agentbuilder proxy
app.include_router(triggers.router)
app.include_router(api_views.router)
app.include_router(auth_views.router)
app.include_router(auth_views.api_auth_router)
app.include_router(product_proxy.router)
app.include_router(spec.router)
app.include_router(adapters.router)
app.include_router(audit.router)
app.include_router(triggers.router)
app.include_router(runs.router)
app.include_router(metrics.router)

@app.get("/health")
async def health():
    from gateway.router import get_router
    gw = get_router()
    health_data = await gw.health_check()
    # Maintain backward compatibility: always return "ok" for basic health
    # while including detailed status in "services" for monitoring
    return {
        "status": "ok",
        "service": "agenticorcha",
        "gateway": "ok",
        "services": health_data.get("services", {}),
        "detail": health_data,
    }

@app.get("/")
async def root():
    return {
        "service": settings.app_name,
        "version": "0.1.0",
        "docs": "/docs",
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "gateway.main:app",
        host=settings.host,
        port=settings.port,
        reload=settings.debug,
    )
