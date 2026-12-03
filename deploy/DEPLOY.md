# AgenticOrcha — 版本化原子发布（releases/current 模式）

> 2026-09 接入。每次发布打成 `releases/<ver>/` 目录，ECS 上通过 symlink 切换。
> 解决了"scp jar 又 scp dist/ 容易漏 + 多个源不同步"问题。
> rollback 一条命令。

---

## 拓扑

```
ECS /opt/orcha/
├── releases/
│   ├── 2026-09-28-1/             ← 第 1 次发布
│   ├── 2026-09-28-2/             ← 第 2 次
│   └── 2026-09-28-3/             ← 第 3 次 (当前)
├── .prev → releases/2026-09-28-2 (rollback 目标)
└── current → releases/2026-09-28-3 (symlink, 原子切)

静态路径 (service unit / nginx 读这里):
/opt/console/agenticorcha-console-web.jar  → /opt/orcha/current/console/agenticorcha-console-web.jar
/var/www/orcha/dist                        → /opt/orcha/current/orcha/dist
/var/www/console/dist                      → /opt/orcha/current/console/dist
/etc/systemd/system/{orcha-gateway,direct-llm,fipai-console}.service
                                            → /opt/orcha/current/systemd/<name>.service
```

---

## 完整发布流程

```bash
# === 在本机 ===
cd /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha

# 1. 构建 (前端 ×2 + Java 后端 + 收集 nginx/systemd 配置)
bash deploy/build-release.sh 2026-09-28-1
# → dist/release-2026-09-28-1.tar.gz

# 2. 上传 tar.gz
scp dist/release-2026-09-28-1.tar.gz ecs:/tmp/

# === 在 ECS 上 ===
# 3. 解压 + 切 symlink + 重启 3 unit (一个原子流程)
sudo bash /opt/orcha/deploy/release-deploy.sh /tmp/release-2026-09-28-1.tar.gz

# 4. 验证 4 路径
for p in / /api/v1/me /admin/ /admin/api/v1/me; do
  curl -sk -o /dev/null -w "$p %{http_code}\n" https://orcha.fipai.cn$p
done
```

预期：

```
/ → 200
/api/v1/me → 401 (未登录, 但服务在)
/admin/ → 200
/admin/api/v1/me → 401
```

---

## 回滚

```bash
# === 在 ECS 上 ===
sudo bash /opt/orcha/deploy/release-rollback.sh
# → 切回 .prev (上次 deploy 时自动记的)

# 或切到任意已存版本
sudo bash /opt/orcha/deploy/release-rollback.sh 2026-09-28-1
```

---

## build-release.sh 做了什么

1. 用户面前端 `pnpm install + pnpm build` → `frontend/dist/`
2. 控制台前端 `pnpm install + pnpm build` → `console-frontend/dist/`
3. Java 后端 `./gradlew bootJar` → `console-backend/.../build/libs/*.jar`
4. 收集 `nginx/orcha.fipai.cn-ssl.conf` + 3 个 systemd unit
5. 写 `VERSION` + `SHA256SUMS`
6. 打包 `release-<ver>.tar.gz`

输出位置：
- `dist/release-<ver>/`  (解包后的目录, ECS 解 tar 用)
- `dist/release-<ver>.tar.gz`  (要 scp 的文件)

---

## release-deploy.sh 做了什么

1. 校验 tar.gz + 解压到 `releases/<ver>/`
2. `sha256sum -c SHA256SUMS` 校验全部文件 (任一不匹配就 rm 整个 release)
3. 记下旧版本到 `.prev/` (hardlink, 0 拷贝成本)
4. 原子切 `current` symlink (一次 `ln -sfn`)
5. 同步 4 个静态路径 symlink (jar + 2 个 dist + 3 个 unit)
6. nginx conf install + syntax test + reload (失败不 reload, 旧 conf 继续跑)
7. chown -R wangsheng (SystemD hardening 要求可写)
8. `systemctl daemon-reload + restart` 3 个 unit
9. curl 4 路径验证

全部幂等：再次跑同一 tar.gz 会拒绝（避免误操作覆盖）。

---

## 已知约束

- `.prev` 只有一层。如果连回滚两次，第二次会失败（没记录更早的版本）。需要回滚到 N 步前时显式指定 `release-rollback.sh <ver>`。
- `secrets.enc.env` (sops) **不**进 release 包 — 它跟代码分开管，详见 `systemd/README.md` §Secrets。
- 当前 ECS 上 `runtime.env` / `secrets.env` 仍在原位，**不**跟着 release 切。如果改了 env 必须手工同步。

---

## 运行环境与鉴权配置

| 变量 | 放哪 | 值 | 说明 |
|---|---|---|---|
| `AGENTICORCHA_RUNTIME_ENV` | systemd unit（写死）或 `runtime.env` | `prod` | 运行环境判定。**不靠命令行参数** —— 生产启动命令是 `python -m uvicorn ...`，`argv[1] == '-m'`，只认 argv 会永远回落 dev。 |
| `AUTH_REQUIRED` | `runtime.env` | `true` | 必须**显式声明**。缺失/非法 → 服务拒绝启动（端口从未打开）。`prod` 口径下为 false → 拒绝启动。 |
| `AGENTICORCHA_FIP_API_TOKEN` | `secrets.env`（sops） | `openssl rand -hex 32` | 内部共享令牌。unified gateway 的写接口、direct_llm 的 `/fast_direct_llm`、Console 的写接口，三方共用这一把。仓库里公开过的弱口令在 `prod` 口径下会拒绝启动。 |

**dotenv 语义**：`override=False` —— OS 环境变量（runtime.env + secrets.env）优先，
env 文件只填补缺失的键。生产配置以 runtime.env / secrets.env 为准。

**direct_llm 的聊天入口不对外**：nginx 只放行 `/direct-llm/health`，
`/direct-llm/fast_direct_llm` 明确 404 —— 那个端点要求 `X-Internal-Token`，
浏览器拿不到共享密钥。真正的调用方是 unified gateway（代理时注入令牌）
和 Console（Java 侧带令牌），都走 `127.0.0.1:7998`。

---

## ECS 首次配置（一次性）

```bash
# 创建 /opt/orcha/releases 与 /opt/orcha/.prev 父目录
sudo mkdir -p /opt/orcha/releases
sudo chown wangsheng:wangsheng /opt/orcha/releases

# 安装 deploy 脚本（不跟 release 走）
sudo mkdir -p /opt/orcha/deploy
sudo cp deploy/release-deploy.sh deploy/release-rollback.sh /opt/orcha/deploy/
sudo chmod +x /opt/orcha/deploy/*.sh

# 第一次跑 release-deploy.sh 之前需要手动 bootstrap:
sudo ln -sfn /opt/orcha/releases/<initial-ver> /opt/orcha/current
# （或先跑一次 build-release.sh + scp + release-deploy.sh, 让脚本建 current）
```

后续每次发布都走 `build-release → scp → release-deploy`。

---

## Phase 4 ops（2026-09 接入）

### 日常监控端点

| 端点 | 用途 | Auth |
|---|---|---|
| `https://orcha.fipai.cn/metrics` | Prometheus 0.0.4 text format (counters / histogram / in-flight) | 无（nginx location 直接 proxy 9998） |
| `https://orcha.fipai.cn/api/v1/observability/dashboard` | DB 大小 + 表行数 + token_usage 24h/7d + 最近 5 个 eval_run/audit_log | `X-Internal-Token: $AGENTICORCHA_FIP_API_TOKEN`（生产是轮换后的强随机值，不是仓库里的 dev 默认值） |
| `https://orcha.fipai.cn/api/v1/observability/dashboard?ping=true` | 上述 + 探测 execd/direct_llm/console 三个 service 的 health | 同上 |

实现：`gateway/middleware_ops.py`（`RequestIdMiddleware` + `MetricsMiddleware`，零外部依赖）。Dashboard 在 `gateway/unified_main.py` 内的 endpoint。

### 每日备份（systemd timer）

```bash
# service + timer (root owned)
systemctl list-timers | grep orcha-backup
# → orcha-backup.timer   Wed 2026-XX-XX 03:30:00 CST  orcha-backup.service

# 手动触发
sudo systemctl start orcha-backup.service
```

`orcha-backup.service` 跑 `/opt/orcha/deploy/backup-data.sh --keep 7`，每日 03:30 CST 一次。

### 备份内容

`/opt/orcha/backups/` 下：
- `dev.db.<UTC-TS>.gz` — gateway 主 SQLite（iterdump → gzip）
- `agent_checkpoints.db.<UTC-TS>.gz`
- `dify_checkpoints.db.<UTC-TS>.gz`
- `manifest.<UTC-TS>.json` — `{ts, current, releases:[{ver, version, size_kb}, ...]}`

每个 .gz 写完做 `gunzip -t` 自检，失败时 timer 进 failed 状态（监控可见）。Prune 保留最近 7 份。

### 还原（对称脚本）

```bash
# 列可用备份（只读, 不需要 root）
sudo bash /opt/orcha/deploy/restore-data.sh --list

# 还原 dev.db 到最新一份
sudo bash /opt/orcha/deploy/restore-data.sh dev.db --latest

# 还原指定 TS
sudo bash /opt/orcha/deploy/restore-data.sh dev.db --ts 20260929T075547Z

# 三个 DB 一起还原
sudo bash /opt/orcha/deploy/restore-data.sh all --latest

# 跳过确认（cron 用）
sudo bash /opt/orcha/deploy/restore-data.sh dev.db --latest --yes
```

**安全：**
- 自动 snapshot 当前 DB 到 `<db>.pre-restore.<TS>.gz`（回滚锚）
- 停 orcha-gateway + orcha-direct-llm 释放 SQLite lock；EXIT trap 重启
- target 路径硬限 `/opt/orcha/data/` 下
- 还原后 `PRAGMA integrity_check` + 文件存在双重校验
- 还原前先 `rm -f $target $target-wal $target-shm`（iterdump 是 CREATE TABLE 序列，必须空 DB）

### nginx conf 管理

`deploy/nginx/orcha.fipai.cn-ssl.conf` 是 repo source of truth（包含 80 redirect + 443 ssl 两个 server block）。`release-deploy.sh` 自动 install 到 `/etc/nginx/conf.d/orcha.fipai.cn-ssl.conf` + `nginx -t` + `systemctl reload nginx`。syntax test 失败时 abort reload，旧 conf 继续跑。

### Python 源码同步（绕过 release tar）

Python 源码（`gateway/`、`workflow/`、`db/`、`shared/` 等）**不**进 release tar。runtime `PYTHONPATH=/opt/orcha/{gateway,db,workflow/direct_llm,...}`，所以源码用单文件 rsync 或 scp 到 `/opt/orcha/`，**永远不**用 `--delete`（参考 `feedback_rsync_disaster.md` — 2026-09-28 把 .venv311 清空的灾难）。

典型操作：
```bash
# 改了一个 gateway 文件
scp gateway/middleware_ops.py ecs:/tmp/orcha-sync/
ssh ecs "sudo install -m 0644 -o root -g root /tmp/orcha-sync/middleware_ops.py /opt/orcha/gateway/middleware_ops.py"
ssh ecs "sudo systemctl restart orcha-gateway"
```

deploy 脚本同步走同样模式（`/opt/orcha/deploy/*.sh` 是 root owned，不跟 release 切）。

### systemd unit 管理

3 个 service 在 `/etc/systemd/system/`，**是 symlink** 到 `/opt/orcha/current/systemd/<name>.service`：

```bash
ls -la /etc/systemd/system/orcha-gateway.service
# → /opt/orcha/current/systemd/orcha-gateway.service

# 改 service 文件 (如加 Environment)
# 1) 编辑 deploy/systemd/orcha-gateway.service
# 2) 下次 deploy 自动覆盖, 或单独 rsync + daemon-reload
```

`Restart=on-failure` + `RestartSec=5s` 是默认。日志走 journalctl（`--no-pager -n 100` 看最近）。

### observability 接入监控

`/metrics` 端点可被 Prometheus / VictoriaMetrics 直接 scrape。建议 scrape interval 15s。`/api/v1/observability/dashboard` 适合做运营 dashboard。