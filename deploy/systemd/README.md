# AgenticOrcha systemd units (M4 整合)

合并后的 AgenticOrcha 产品 = 3 个 systemd unit + nginx(在 `../nginx/`):

| Unit | 用途 | 端口 | 依赖 |
|---|---|---|---|
| `orcha-gateway.service` | 用户面 Python gateway (Starlette) | 9998 | network |
| `orcha-direct-llm.service` | DirectLLM SSE 服务 | 7998 | network |
| `fipai-console.service` | 运营控制台 Java 后端 (Spring Boot) | 8088 | network, `Wants=orcha-gateway` |

## 拓扑

```
                        browser (orcha.fipai.cn)
                                 │
                                 ▼
                       ┌─────────────────┐
                       │   nginx (443)   │
                       └─────────────────┘
                          │      │      │
            /             │   /api/    /admin/   /admin/api/
            ▼             ▼      │      │      │
      ┌──────────┐   ┌────────────┐  ┌──────────┐  ┌────────────────┐
      │ /var/www │   │ orcha-     │  │ /var/www │  │ fipai-console  │
      │ /orcha/  │   │ gateway    │  │ /console/│  │ (Java :8088)   │
      │ dist/    │   │ (Python    │  │ dist/    │  │                │
      │ 用户面SPA│   │  :9998)    │  │ Console  │  │                │
      └──────────┘   └────────────┘  │ SPA      │  └────────────────┘
                      │      ▲       └──────────┘
                      │      │ InternalToken
                      │      │ Interceptor
                      ▼      │
                  ┌────────────┐
                  │ orcha-     │
                  │ direct-llm │
                  │ (:7998)    │
                  └────────────┘
```

## 部署(在 ECS 上)

```bash
# 1. 上传 unit 文件
scp deploy/systemd/*.service ecs:/tmp/

# 2. 安装 (替换已有的)
ssh ecs bash <<'REMOTE'
set -e
for u in orcha-gateway orcha-direct-llm fipai-console; do
  if [ -f /etc/systemd/system/$u.service ]; then
    cp /etc/systemd/system/$u.service /etc/systemd/system/$u.service.bak-$(date +%Y%m%d)
  fi
  cp /tmp/$u.service /etc/systemd/system/$u.service
done
systemctl daemon-reload

# 3. ⚠️ 一次性 chown (M6 新 unit 用 wangsheng 跑,但 /opt/orcha 原是 root:root)
# Python 写 /opt/orcha/unified_runtime.log 需要 wangsheng 可写
chown -R wangsheng:wangsheng /opt/orcha/

# 4. 杀掉旧的遗留进程 (避免 9998/7998 被旧进程占着新 unit 启动失败)
pkill -9 -f 'gateway.unified_main' 2>/dev/null || true
pkill -9 -f 'workflow.direct_llm.main' 2>/dev/null || true
systemctl reset-failed orcha-gateway.service orcha-direct-llm.service fipai-console.service

# 5. 重启 (按依赖顺序)
systemctl restart orcha-gateway.service
systemctl restart orcha-direct-llm.service
systemctl restart fipai-console.service

# 6. 验证
for p in /api/v1/me /health; do
  curl -s -o /dev/null -w "$p %{http_code}\n" http://127.0.0.1:9998$p
done
systemctl status orcha-gateway.service orcha-direct-llm.service fipai-console.service --no-pager
REMOTE
```

## 关键设计

**`Wants=orcha-gateway.service`(软依赖)**:Console 启动不阻塞等 gateway,但当 systemd 启动整个 multi-user.target 时,会顺带把 gateway 拉起来。如果 gateway 挂了,Console 还能继续响应 `/api/v1/me`(直接 JWT 解码,不走 gateway)。

**没强制 `After=orcha-gateway.service`**:理由同上 — Console 启动不应该阻塞等 gateway。但 ECS 上网络/systemd 启动顺序保证 network 先于所有 service。

**3 个 unit 都有相同的安全 hardening 块**(`ProtectSystem=strict` / `RestrictNamespaces=true` 等)— 把 Console 那一套对齐过去,提高 orcha-gateway 的安全姿态。

## 已知约束

- orcha-direct-llm 当前不在 ECS 上跑 `InternalTokenInterceptor` 鉴权(它直接接受流量),M4 不动。
- 老 `fipai-gateway.service` / `fipai-runtime.service` / `fipai-middleware.service` 是上一代遗留,M5 重构阶段逐步退役。
- **ProtectSystem=strict + ReadWritePaths**(orcha-gateway/direct-llm): M4 hardening 把整个文件系统变只读,Python 写 `unified_runtime.log` 会失败 → 必须显式列 `/opt/orcha /opt/orcha/logs /var/log` 为可写。
- **chown /opt/orcha**: 新 unit 用 `User=wangsheng`,但 `/opt/orcha` 历史是 root:root,首装时需要 `chown -R wangsheng:wangsheng /opt/orcha/`。否则 Python 启动会报 `Unable to configure handler 'file'`。
- **EnvironmentFile 格式**: `/opt/orcha/runtime.env` 用的是 `export X=Y` 格式,systemd 不识别(`Ignoring invalid environment assignment`),但 `launch-orcha.sh` 内部也做了 export,所以关键 env 仍在。如果改用 systemd 的 EnvironmentFile,要把 `export ` 前缀去掉。
