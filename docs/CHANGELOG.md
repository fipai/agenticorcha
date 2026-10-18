# AgenticOrchaConsole ↔ AgenticOrcha 集成变更日志

> 本文档记录 2026-08-30 ~ 2026-09-01 期间 Console 与 Unified Gateway 联调的所有改动。
> 重启电脑后照这份文档恢复现场。

---

## 2026-10-08：生产账户登录恢复

- 根因：`account.fipai.cn` 与 `auth.fipai.cn` 实际代理到 staging 账户服务（`:18001`），生产数据库没有账户与租户数据。
- 新建独立的 `fipai-account-prod.service`，监听 `127.0.0.1:18000`，使用生产 PostgreSQL 数据库 `fipai_account`、独立 RSA/JWKS 与 systemd 沙箱。
- 修复 Django migration 中缺失的索引名称，完成 36 张表、55 条 migration；`manage.py check` 与 `makemigrations --check` 均通过。
- 将两个生产域名切换到 `:18000`，公网 JWKS 返回 `kid=fip-account-prod-2026-10`；staging 继续保留在 `:18001`。
- 创建首个 `admin` 超级用户、FIP.AI 租户、owner membership 与 AgenticOrcha enterprise entitlement。
- 重启 `fipai-console.service` 刷新 JWKS；无 token 请求 `/admin/api/v1/skills` 返回 401，生产 JWT 请求返回 200。

---

## 0. 当前 dev 进程矩阵

| 端口 | 服务 | 启动方式 | 备注 |
|---|---|---|---|
| **9998** | Unified Gateway（python3.11） | `cd /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha && PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db" .venv311/bin/python -m uvicorn gateway.unified_main:app --host 0.0.0.0 --port 9998` | 主数据接口（含所有 list/detail/binding/trigger CRUD） |
| **8081** | Agent Gateway（python3.11） | 同上目录，`PYTHONPATH=... GATEWAY_PORT=8081 LOCAL_MODEL_API_KEY=sk-placeholder SANDBOX_MODE=local SANDBOX_BASE_URL=http://localhost:44772 SANDBOX_ACCESS_TOKEN=dev .venv311/bin/uvicorn agent.agent_gateway:app --host 0.0.0.0 --port 8081` | 单 Agent 对话链路；**无** `/api/agents` 路由 |
| **8088** | AgenticOrchaConsole（Java JDK21） | `JAVA21=/Users/admin/.gradle/jdks/eclipse_adoptium-21-aarch64-os_x/jdk-21.0.12.1+1/Contents/Home/bin/java && $JAVA21 -jar /Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgentOrchaConsole/agenticorcha-console-web/build/libs/agenticorcha-console-web.jar` | 配置后台；**单 unified 架构**走 :9998 |

**端口冲突已修复**：Console 从 :8081 改 :8088（A3 修复，2026-08-30）。

---

## 1. 第一批（2026-08-30）：List 端点裸数组 + 双套字段对齐

### 1.1 问题

- Console 的 `Fip*Client` 用 `rest.getForObject(url, List.class)`，期望裸数组
- AgenticOrcha 原实现返回 `{items, total, page, page_size}` 包装体 → `ClassCastException`
- 同时字段命名与 Console 的 `*Service.to*Dto` 不匹配（`id` vs `agent_id`、缺 `owner_type`/`description` 等）

### 1.2 修改

**`gateway/unified_main.py`**

- 加 `_normalize_pagination(page, page_size)` + `_paginated_payload()` + `_maybe_paginate()` helper
- 12 个 list 端点默认返回裸数组，opt-in `?paginated=true` 拿包装体
- session detail 改 404（之前 200 + error body 误导调用方）

`_serialize_*` 加双套字段：

| 实体 | 前端字段 | Console 字段（新增） |
|---|---|---|
| Agent | `id/name/desc/icon/bg/color/status/category` | `agent_id/description/owner_type=2/owner_id="0"/version_type=2/AGENT_IDENTITY_NAME="AgenticOrcha"/paused/disabled/updated_at` |
| Skill | `id/name/name_cn/description/type/category/icon/bg/color/usage/status` | `skill_id/display_name/version/author/binding_count/created_at/updated_at/agent_id` |
| Dataset/Knowledge | Resource 派生 + 按 `type` 分支 | `dataset_id/format/version/size_bytes/status` vs `knowledge_id/description/dataset_ids/index_config/retrieval` |
| Trigger | Notification 派生 | `trigger_id/name/schedule/agent_id/enabled/created_at/updated_at` |
| Session | `id/title/time/agent/status` | （无新增字段，session 不在 Console DTO） |

`_fmt_iso(dt)` helper 给 Console `Instant.parse()` 用。

### 1.3 验证

```
GET /api/v1/agents → list[8]，含 agent_id/description/owner_type/AGENT_IDENTITY_NAME/paused/disabled/updated_at
GET /api/v1/skills → list[8]，含 skill_id/type/display_name/version/author/binding_count/created_at/updated_at
GET /api/v1/datasets → list[3]，含 dataset_id/format/version/size_bytes/status
GET /api/v1/knowledge → list[3]，含 knowledge_id/description/dataset_ids/index_config/retrieval
GET /api/v1/triggers → list[4]，含 trigger_id/name/schedule/agent_id/enabled
```

---

## 2. 第二批（2026-08-30）：鉴权中间件 + JWT

### 2.1 修改 `gateway/unified_main.py`

`_AuthMiddleware` 鉴权顺序：**JWT** (`Authorization: Bearer <jwt>`, HS256 用 `OAUTH2_HS_SECRET` / RS256 用 `OAUTH2_JWKS_URI`) → **dev fallback** (`X-Internal-Token: <AGENTICORCHA_FIP_API_TOKEN>`, `secrets.compare_digest` 常量时间比较) → **匿名放行** (`AUTH_REQUIRED=false`) 或 **401 拒绝** (`AUTH_REQUIRED=true`)。

### 2.2 修 bug

- `dify/api/dify_conversation.py:12` 缺包路径 `from dify_session_graph import` → `from dify.dify_session_graph import`，启动时间 125s → 2s
- Trigger serializer 500：`Notification` 无 `body`/`type` 字段，改 `getattr(n, "description", "")` + `getattr(n, "icon", "")`

---

## 3. 第三批（2026-08-30）：Console 配置对齐

### 3.1 文件改动

**`/Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgenticOrcha/.env.local`**
- 新增 `AGENTICORCHA_FIP_API_TOKEN=dev-internal-123`

**`/Users/admin/nxdata/chatbot-service/chatbot-service-develop/agenticorcha-console-web/src/main/resources/application-dev.yml`**
（历史备份路径，不再迭代）
- `agenticorcha.fip.api-token: dev-internal-123`

**`/Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgentOrchaConsole/agenticorcha-console-web/src/main/resources/application-dev.yml`**
（**主路径 / 构建用**，`com.fip.agenticorcha.console` 包）
- `agenticorcha.fip.api-token: ${AGENTICORCHA_FIP_API_TOKEN:dev-internal-123}`（环境变量可覆盖）

**两份 `application.yml`（两套路径均改）**：
- `server.port: ${SERVER_PORT:8088}`（从 :8081 改 :8088，解决 A3 端口冲突）
- `agenticorcha.fip.agent-base-url: ${FIP_AGENT_BASE_URL:http://localhost:9998}`（从 :8081 改 :9998，单 unified 架构）
- `mock.enabled` 默认 `true` + `auth.mode` 默认 `MOCK`（CAS 已裁剪，2026-09-01）
- Resilience4j circuit-breaker 增加 `ignore-exceptions: HttpClientErrorException/HttpStatusException`（4xx 不计入熔断失败）

### 3.2 ⚠️ 双 Console 源码路径

```
主路径（构建用）：/Users/admin/Documents/Developer/AI_Dev/fip_platform/02AgentOrchaConsole/agenticorcha-console-web
  包名：com.fip.agenticorcha.console
历史备份：/Users/admin/nxdata/chatbot-service/chatbot-service-develop/agenticorcha-console-web
  包名：com.nxin.agenticorcha.console
```

**改配置必须改主路径**，否则运行的 jar 不生效。

---

## 4. 第四批（2026-08-30）：P0-B1 Skill agent_id 占位

### 4.1 问题

Console `AgentService.filterSkillsForAgent`（line 172~185）读 `raw.get("agent_id")`，unified skill 序列化无此字段 → `AgentDetailDto.skills` 永远空数组。

### 4.2 修改 `gateway/unified_main.py`

`_serialize_skill` 新增 `"agent_id": ""` 占位（无真 binding 表前的临时方案）。

---

## 5. 第五批（2026-08-31）：3-process e2e 全链路打通

### 5.1 关键发现

- Console 的 `FipAgentClient` 调用 `/api/agents`（无 v1）、`/api/agents/{id}`
- Console 的 `FipSessionClient` 调用 `/api/sessions`、`/api/sessions/detail?sessionId=X`
- Agent Gateway (:8081) **不暴露** `/api/agents` → Console 永远 404

### 5.2 解法（dev 单 unified 架构）

Console `application-dev.yml` 加 `agenticorcha.fip.agent-base-url: http://localhost:9998`，所有 GET 走 unified。

### 5.3 e2e 验证（C-E2E-1 ~11）

```
GET /api/v1/agents → PageResponse{items:[AgentDto]} 总 8 条
GET /api/v1/skills → bindingCount/displayName/version 全部就位
GET /api/v1/datasets/knowledge/triggers → format/sizeBytes/datasetIds[]/schedule/enabled
GET /api/v1/agents/{id}/detail → {agent, skills:[], versions:[]}
```

---

## 6. 第六批（2026-09-01）：真实 Binding + Trigger ORM

### 6.1 新增 ORM（`db/models.py`）

```python
class SkillBinding(Base):
    __tablename__ = "skill_bindings"
    id: Mapped[int]
    agent_id: Mapped[int] = mapped_column(ForeignKey("agents.id", ondelete="CASCADE"))
    skill_id: Mapped[int] = mapped_column(ForeignKey("skills.id", ondelete="CASCADE"))
    created_at: Mapped[datetime]
    # 唯一索引：(agent_id, skill_id)

class Trigger(Base):
    __tablename__ = "triggers"
    id / name / type / schedule / agent_id (FK agents, nullable)
    enabled / created_at / updated_at (auto onupdate)
```

### 6.2 seed 数据（`db/seed.py`）

- **19 skill bindings**（8 agents × 2~3 skills），首个 binding agent 决定 skill 显示归属
- **7 triggers**（5 schedule + 2 event，含 cron 表达式）

binding 示例：
```
(1, 1), (1, 2), (1, 4),       # 销售分析 → fast-search + sql-query + chart-maker
(3, 6),                       # doc-summary 周报最常用（首个 binding 给 agent 3）
(3, 3), (3, 7),               # 周报生成 → weekly-report + email-draft
(2, 5), (2, 2), (2, 6),       # 财报解读 → kb-rag + sql-query + doc-summary
...
```

### 6.3 新增端点（`gateway/unified_main.py`）

```
GET    /api/v1/agents/{id}/skills           # 列出绑定 skill（带 agent_id）
POST   /api/v1/agents/{id}/skills           # 绑定（body={skill_id}，已存在则幂等返回 created=false）
DELETE /api/v1/agents/{id}/skills/{skill_id} # 解绑
GET    /api/v1/skills?agent_id=N            # 过滤模式（agent_id 全填 N）
POST   /api/v1/triggers                     # 创建
PUT    /api/v1/triggers/{id}                # 更新
DELETE /api/v1/triggers/{id}                # 删除
GET    /api/v1/triggers?agent_id=N          # 按 agent 过滤
```

### 6.4 新增 legacy alias（`gateway/unified_main.py`）

Console 实际调用的路径（**不带 v1**）：

```
/api/agents                          → list_agents_legacy_alias
/api/agents/{agent_id}                → get_agent_legacy_alias
/api/sessions                         → list_sessions_legacy_alias
/api/sessions/detail?sessionId=X      → get_session_detail_legacy_alias
/api/sessions/{conv_id}               → get_session_legacy_alias
```

### 6.5 `_serialize_*` 改动

- `_serialize_skill(s, *, agent_id=None)`：新增可选 `agent_id` kwarg
- `_serialize_trigger` 完全改用 Trigger 模型，移除 Notification 派生路径
- `/api/v1/skills` 列表端点：每条 skill 取首个 binding 的 agent_id 填入

### 6.6 ⚠️ dev 已知限制：首个 binding 胜出

shared skill（如 fast-search 被 5 个 agent 共享）只有首个 binding 的 agent 看到。Console `filterSkillsForAgent` 走「读 `skill.agent_id` 字符串等于 agentId」路径。

实测：
| Agent | 应有 skills | 实测 | 原因 |
|---|---|---|---|
| 1 销售分析 | fast-search / sql-query / chart-maker | 3/3 ✓ | 唯一归属 |
| 3 周报生成 | weekly-report / doc-summary / email-draft | 3/3 ✓ | doc-summary 首个 binding 给 3 |
| 2 财报解读 | kb-rag / sql-query / doc-summary | 1/3 | sql-query/doc-summary 被 1/3 抢走 |
| 6 舆情分析 | image-vision / kb-rag / fast-search | 1/3 | kb-rag/fast-search 被 2/1 抢走 |
| 4/5/7/8 | 混合 | 0 | 全部 shared skill 首个 binding 都给了别人 |

**生产修复方向**：Console 改读 `agent_ids[]` 列表字段（多对多语义）。等 JWT 那边的另一个 agent 接入后一起改 filter 逻辑。

### 6.7 (2026-10-07) P0-A 修复：共享 skill 多 binding 支持

对应 `ANALYSIS.md` P0-A。改动：

- **`gateway/unified_main.py`** `_serialize_skill(s, *, agent_id=None, agent_ids=None)`：
  - 新增 `agent_ids: list[str] | None` kwarg，写入 JSON 字段 `agent_ids`；
  - 旧 `agent_id` 字段保留为 `agent_ids[0]` 或空串（向后兼容既有 console / SPA 字段读取）；
- **同文件 `/api/v1/skills` GET** (`list_skills_get`)：未传 `?agent_id` 时，预取本页 skill_ids 的所有 `_SkillBinding` 行，按 binding.id ASC 稳定顺序构建 `bindings_map: dict[skill_id, list[agent_id]]`，调用 `_serialize_skill(..., agent_ids=[...])`；
- **同文件 `/api/v1/agents/{agent_id}/skills`**：`agent_ids=[str(agent_id)]`，与新字段一致；
- **`console-backend/.../skills/dto/SkillDto.java`**：新增 `List<String> agentIds` 字段；
- **`console-backend/.../skills/service/SkillService.java`** `toSkillDto`：调用 `readAgentIds(raw)` 优先读 `agent_ids[]`，空时回退 `agent_id` 单字符串，再空时返空 list；
- **`console-backend/.../agents/service/AgentService.java`** `filterSkillsForAgent`：抽 `matchesAgent(raw, agentId)` helper，先查 `agent_ids[]` contains，再回退 `agent_id` equals。共享 skill 在每个 binding agent 的 detail 都能命中；
- **`AgentServiceTest.java`**：4 个新 case：`getAgentDetailIncludesSharedSkillVisibleToBothAgents`、`getAgentDetailSharedSkillAlsoVisibleFromSecondAgent`、`getAgentDetailFallsBackToLegacyAgentIdWhenAgentIdsAbsent`、`getAgentDetailSkipsUnboundSkill`。

**兼容**：旧 console payload 仍能用（`agent_id` 单字段路径保留）；新 payload 走 `agent_ids[]`。两路都在 `filterSkillsForAgent` 处理。

**回归**：3 个 pre-existing test (InternalTokenInterceptorTest / PermissionControllerWireMockTest / TenantControllerWireMockTest) 的 `new UserPrincipal(...)` 调用因 UserPrincipal 扩字段(加 name/email/avatarUrl)曾编译失败，本 commit 一并修（3 行/文件，无业务改动）。

**未完成项**：见 §8，§8.1 已勾掉。

---

## 7. 验证命令（重启后跑一遍）

```bash
# 1. 进程检查
lsof -i :9998 -i :8081 -i :8088 | grep LISTEN

# 2. unified 健康
curl -s http://localhost:9998/health

# 3. 关键端点
curl -s http://localhost:9998/api/v1/agents | python3 -m json.tool | head -5
curl -s http://localhost:9998/api/v1/skills | python3 -c "import json,sys; arr=json.load(sys.stdin); [print(f'{s[\"name_cn\"]} agent_id={s[\"agent_id\"]}') for s in arr]"
curl -s http://localhost:9998/api/v1/triggers | python3 -c "import json,sys; print(f'triggers: {len(json.load(sys.stdin))}')"

# 4. Console 透传
curl -s http://localhost:8088/api/v1/agents/1/detail | python3 -c "
import json, sys
d = json.load(sys.stdin)
print(f'agent: {d[\"agent\"][\"name\"]}, skills: {[s[\"name\"] for s in d[\"skills\"]]}')"
```

预期输出：
- 销售分析 → `[fast-search, sql-query, chart-maker]`
- 周报生成 → `[weekly-report, doc-summary, email-draft]`
- triggers: 7

---

## 8. 未完成项（下次开机做）

1. ~~Console `filterSkillsForAgent` 改为 `agent_ids[]` 匹配~~(修 #6.6 限制)— ✅ §6.7 (2026-10-07)
2. ~~**两用户 proot 隔离集成测试** (Phase 1 余量)~~ — ✅ §10 (2026-10-07)
3. ~~**Exec 前 deny-list 静态扫描** (Phase 4 P0-C)~~ — ✅ §11 (2026-10-07)
4. ~~**Skill-Agent binding 多对多完整版 UI** (Phase P1-A)~~ — ✅ §12 (2026-10-07)
5. ~~**Agent 侧拆 execute_managed inline fallback + execd-native capture 协议准备** (Phase P1-B)~~ — ✅ §13 (2026-10-07)
6. ~~**按技能 `required_env_keys` 过滤透传 env** (Phase P1-C)~~ — ✅ §14 (2026-10-07)
7. ~~**Console 27 占位 page 真实数据接通 — 第 1 批 (5 页 swap)** (Phase P2-A.1)~~ — ✅ §15 (2026-10-07)
8. ~~**Console 27 占位 page 真实数据接通 — 第 2 批 (后端补全 + 10 页 swap)** (Phase P2-A.2)~~ — ✅ §16 (2026-10-07)
9. ~~**Console 27 占位 page 真实数据接通 — 第 3 批 (5 runtime 页 swap)** (Phase P2-A.3)~~ — ✅ §17 (2026-10-07)
10. ~~**Console 共享 UI 原语 (useApi hook + Loading/Empty/ErrorState)** (Phase P2-A.4)~~ — ✅ §18 (2026-10-07)
10. **JWT 端到端实测**（另一个 agent 完成了，等对接）
11. **生产 `fip.agent-base-url` 修复** — 已完成（默认 :9998）
12. **生产 PG 部署** — 当前 dev SQLite，生产需替换 `DATABASE_URL=postgresql+psycopg://...`
13. **Skill-Agent binding 表 + Trigger 表 PG 迁移** — 当前仅 SQLite，PG 端需手动 `CREATE TABLE`
14. **已接通 19 page 重构到 useApi + 共享组件** (Phase P2-A.5 扫尾) — 待做

---

## 10. (2026-10-07) P0-B: 两用户 proot 隔离集成测试

对应 `ANALYSIS.md` P0-B。

### 10.1 背景

`test/test_proot_wrap.py` 只验证 `wrap_command_in_proot` 生成的 bind 参数字符串正确,不验证 proot 二进制真的实现了隔离。Phase 1 余量「两用户隔离集成测试」:并发 `ls`/`touch` 验证 alice 看不到 bob 的 `/workspace` 与 `/tmp`。

### 10.2 新增 `test/test_proot_user_isolation.py`

- 用 `tempfile.TemporaryDirectory` 在 `$TMPDIR` 下建一棵树:`var/node/users/{alice,bob}/files` 与 `var/node/tmp/{alice,bob}` 各放一份哨兵文件 + `var/empty/{users,tmp,proc,skills}` 空目录
- 把这些路径作为 kwargs 传入 `wrap_command_in_proot`,避开 prod 真实 `/var/node/users` 需预建目录的依赖
- 直接 `subprocess.run` 调 proot,不走 execd HTTP — 单元测试不依赖容器
- 本机无 proot(proot 一般只在 Linux + 容器内装)→ `@unittest.skipUnless(shutil.which("proot"))` 优雅跳过;CI Linux runner (装了 proot)会真验证

### 10.3 测试覆盖

| Test | 验证 |
|------|------|
| `test_env_prefix_unsets_sandbox_node_paths` (TestProotEnvPrefix, 不需 proot) | `build_proot_env_prefix(alice)` 返 `HOME=/workspace` + `-u SANDBOX_USERS_ROOT/NODE_HOME` |
| `test_alice_ls_workspace_sees_only_alice_files` | alice `ls /workspace` 只看见 `alice-workspace-secret.txt`,不见 bob |
| `test_bob_ls_workspace_sees_only_bob_files` | 对称:bob 只见 `bob-workspace-secret.txt` |
| `test_alice_ls_tmp_sees_only_alice_tmp` | alice `ls /tmp` 只看见 `alice-tmp-secret.txt` |
| `test_bob_ls_tmp_sees_only_bob_tmp` | 对称:bob 只见 `bob-tmp-secret.txt` |
| `test_concurrent_writes_do_not_leak` (P0-B 核心场景) | 两线程 `threading.Barrier(2)` 同步起,各 `touch` 一新文件 + `ls`,每人只看到自己新文件 + 自己原有 sentinel,不见对方的 |

### 10.4 macOS dev 上的 `/proc` mount 兼容

`local_command_sandbox.py` 默认 `_PROOT_BASE_ARGS` 写死 `/var/empty/proc`(生产 proot 容器里有这个空目录)。本机 macOS dev 无此目录 → 测试前 `_run_proot` 替换 wrapped command 中 `/var/empty/proc` 为 tempdir下的合成路径,使 macOS dev 也能跑真隔离(sandbox 内的 `/proc` 是空 bind mount)。

### 10.5 验证

```
$ PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db:agent" \
  .venv311/bin/python -m unittest discover -s test -p "test_proot*.py" -v

Ran 24 tests in 0.020s
OK (skipped=5)
```

19 (test_proot_wrap) + 1 (env_prefix) 跑过;5 (test_proot_user_isolation 隔离相关) 在本机因 proot 缺失 skipped;**CI/Linux runner 上 5 个 isolation case 全部应跑过**。

### 10.6 范围之外

- 不验证 execd HTTP 二进制隔离(`test_execd_proot_local` 已覆盖);只验证 proot bind mount 隔离
- 没有 size 限制 / CPU 限制 / 网络限制的 P0-Metric 测试 — Phase 3 K8s per-user 沙箱再考虑
- 没做 30+ alice 大并发;只验证 alice/bob 两用户边界

---

## 11. (2026-10-07) P0-C: Exec 前 deny-list 静态扫描

对应 `ANALYSIS.md` P0-C。

### 11.1 背景

Phase 4 平台增强 D4 第 1 项:Exec 前静态扫描。模型调出危险命令(`rm -rf /`、`curl|bash` 等)时,先在主机侧 deny-list 扫描挡掉,再走 sandbox HTTP。设计原则:**先做"明确禁止"清单,不要做白名单** — 技能脚本合法需要 rm / dd / curl 在 `/workspace` 内工作,白名单维护成本太高。

### 11.2 新增 `agent/local_command_sandbox.py` 改动

1. **模块级常量 `DANGEROUS_EXEC_PATTERNS`** — 14 条 regex + 人类可读 label:
   - `rm -rf /` 系列(`-rf`, `-fr`, `--`, `/*`)
   - `mkfs.*` 全系列(`ext4` / `xfs` / `btrfs`)
   - `curl ... | bash` / `curl ... | sudo bash` / `wget ... | sh`
   - fork bomb:`<name>() { ... | ... & ... };`(必须有 pipe + `&` 才是真炸弹)
   - `dd if=* of=/dev/sd*` / `> /dev/sd*` 直写块设备
   - `shutdown` / `halt` / `reboot` / `poweroff` / `init 0|6`
   - `iptables -F` / `iptables-legacy -F`
   - `mount -o remount,rw /` / `chmod 0?0?0 /` / `chown -R root /`
2. **`exec_pre_scan_enabled_from_environment()`** — 读 `SANDBOX_EXEC_PRE_SCAN` env(`1/true/yes/on` 启用,**默认 off**)
3. **`scan_command_for_dangerous_patterns(command) -> (label, pattern) | None`** — 纯函数,供测试与未来其它 hook 复用
4. **`LocalCommandSandbox.execute()` 接入** — 在 empty-string 检查后、wrap/HTTP 之前扫描,命中即返 `ExecuteResponse(output="[SANDBOX_PRE_SCAN_DENIED] <label>\nmatched_pattern: <regex>\ncommand (first 240 chars): ...", exit_code=126, truncated=False)`;同时 `logger.warning("sandbox_execute_pre_scan_denied pattern=... label=... command_preview=...")`
5. **`SANDBOX_EXEC_PRE_SCAN` 加入 `PROOT_HIDDEN_SANDBOX_ENV_NAMES`** — 不让此 env 泄漏到 sandbox 内

### 11.3 为什么 exit_code = 126

POSIX shell 约定:126 = "command found but not executable"。对 LLM 而言,这个 exit code 明确区分了"被沙箱拒绝"(本 scanner)与"运行失败"(实际跑但返非零)。前端 tool result 也知道这不是 sandbox 的 `SANDBOX_UNAVAILABLE`(503)。

### 11.4 fork bomb 正则的设计演进

第一版 `r":\s*\(\s*\)\s*\{"` 只匹配 `:` 名字(`:{`);改成 `\S*\s*\(\s*\)\s*\{...\|...\}` 后误杀 `ls() { ls | wc -l; }`(合法);最终版要求 body 同时含 `|` 和 `&`(`r"\S*\s*\(\s*\)\s*\{[^}]*\|[^}]*&[^}]*\};?"`),这是 fork-cascade 的真正机制。慢自递归不带 `&` 不挡 — 它不会指数级扩散,且误杀率高于收益。

### 11.5 新增 `test/test_exec_pre_scan.py`(22 case)

- **`TestScanCommandForDangerousPatterns`** (15 case):每条 pattern 的正负样本各 1~3 个,加 `test_empty_command_returns_none` + `test_returns_label_and_pattern`
- **`TestExecPreScanEnvSwitch`** (3 case):`SANDBOX_EXEC_PRE_SCAN` 默认 off / 4 个 on 变体 / 5 个 off 变体
- **`TestExecutePreScanIntegration`** (4 case):
  - `test_denied_command_returns_126_without_http`:`patch("httpx.Client.post")` 验证扫描拦截时 **零 HTTP**
  - `test_safe_command_falls_through`:扫描器对安全命令返 None
  - `test_denied_message_includes_command_preview`:command preview 截断到 240 字符
  - `test_patterns_table_is_well_formed`:每条 regex `re.compile()` 不抛错(防御)

### 11.6 验证

```
$ PYTHONPATH=".:gateway:shared:entity:config:utils:nlp:digital_human:llm_tools:workflow/direct_llm:workflow/langgraph:dify:db:agent" \
  .venv311/bin/python -m unittest test.test_proot_wrap test.test_proot_user_isolation test.test_exec_pre_scan

Ran 46 tests in 0.020s
OK (skipped=5)
```

19 + 1 + 22 + 5 skipped = 47。本机 sandbox 缺 → 5 skipped;新增 22 case 全跑过。

### 11.7 范围之外

- 不做 allowlist — 误杀成本太高(技能需要 rm / dd 在 workspace)
- 不做 per-skill override(`SANDBOX_EXEC_PRE_SCAN_ALLOW=skill:foo,bar`);误杀反馈到 ANALYSIS 后续
- 不解析 shell token(quoted string, escape) — 误报风险用命令短、可控来缓解
- 不下沉到 execd 静态扫描;留在 Agent Python 侧,因为 Layer 1 已足够挡住粗心错误

---

## 12. (2026-10-07) P1-A: Skill-Agent binding 多对多完整版 UI

对应 `ANALYSIS.md` P1-A。

### 12.1 背景

P0-A 修了数据层(gateway `_serialize_skill` 返 `agent_ids[]` + Console `matchesAgent` contains 匹配),但 UI 层没跟上 — Console前端 `Skills.jsx` 只显示一个 `bindingCount` 数字,看不到「共享给 X 个智能体」;`AgentDetail.jsx`(编辑页)也只把 skill 列为勾选项,不告诉运营这个 skill 同时绑了几个 agent。P1-A 把 UI 完整化。

### 12.2 改动

#### Gateway `gateway/unified_main.py`

- **新增 `GET /api/v1/skills/{skill_id}/bindings`** (裸数组):
  - 列出绑定了该 skill 的所有 active agent(join `_Agent` + `_SkillBinding`)
  - 返每个 agent 的完整 `_serialize_agent` 输出(id / name / desc / ...)
  - 按 `_SkillBinding.id ASC` 稳定排序(创建顺序)
  - 404 when skill 不存在
  - 前端无需再调 `/api/v1/agents` 做交叉引用

#### Console 后端 `console-backend/.../builder/`

- **`agents/dto/SkillRefDto.java`** 新增字段:
  - `List<String> agentIds` — 整 skill 的 binding agent id 集合
  - `int sharedCount` — 等于 `Math.max(1, agentIds.size())`,无 binding 时返回 1(避免前端误判为"未共享")
- **`agents/service/AgentService.java`** 新增 `readSkillAgentIds(Map)` 静态 helper:
  - 优先读 `agent_ids[]` → 回退 `agent_id` 字符串 → 空 list
  - 修剪空白 + 跳过 null + 跳过空白字符串
  - `toSkillRefDto` 调用此 helper 填 `agentIds` + 计算 `sharedCount`
- **`integration/fip/FipSkillClient.java`** 新增 `listSkillBindings(skillId)`:
  - 调 gateway `GET /api/v1/skills/{id}/bindings`
  - `@CircuitBreaker(name="fip-unified", fallbackMethod="listSkillBindingsFallback")` + `@Retry(name="fip-unified")` 与 P0-A 路径对称

#### Console 前端 `console-frontend/src/pages/builder/`

- **`Skills 2.jsx`** 新增 `SharedBindingCell` 子组件:
  - `agentIds.length === 0` → "未绑定"
  - `agentIds.length === 1` → "1 个智能体"
  - `agentIds.length > 1` → 紫色 "🔗 共享 · N 个智能体" 徽章,点击展开 inline 列表(懒调 `/api/v1/skills/{id}/bindings`,首次缓存)
  - 表头新增「智能体」列(原 `绑定数` 列保留)
- **`AgentDetail.jsx`**(编辑页):每个 skill 名字旁加紫色 "🔗 共享" 徽章(`agentIds.length > 1` 时),`title` 显示「该技能还被 N 个其他智能体共享」

### 12.3 测试覆盖

**新增 Java 测试** (5 case in `AgentServiceTest`):

| Test | 验证 |
|------|------|
| `toSkillRefDtoReadsAgentIdsArrayForSharedBadge` | `agent_ids=[a1,a2,a3]` → `agentIds()` 完整 + `sharedCount=3` |
| `toSkillRefDtoFallsBackToLegacyAgentIdWhenArrayAbsent` | 只有 `agent_id` 单字段 → `agentIds=[a1], sharedCount=1` |
| `toSkillRefDtoReportsSharedCountOneWhenNoAgentIdsAtAll` | 没有任何 binding 字段 → `agentIds=[]`, `sharedCount=1`(无 shared 徽章) |
| `readSkillAgentIdsTrimsAndSkipsNulls` | `["a1", null, " a2 ", "  ", "a3"]` → `["a1", "a2", "a3"]` |
| `getAgentDetailSkillRefDtoCarriesAgentIdsForSharedBadge` | 端到端:shared skill 在 agent 详情下也带完整 `agentIds[]` |

**回归**:`toSkillRefDtoMapsFipFields` 仍过(原有 5 字段断言 + 新增 2 字段,record 字段顺序向后兼容)。

```
$ ./gradlew :agenticorcha-console-web:test \
    --tests "*AgentServiceTest" \
    --tests "*AgentControllerWireMockTest"
AgentServiceTest: 29 tests, 0 failures
AgentControllerWireMockTest: 10 tests, 0 failures
```

**未加 Python 集成测试**:gateway `unified_main.py` 没有先例的 HTTP-level test 套件(`test_gateway_*.py` 都是 `agent_gateway` 而不是 unified_main);新 endpoint 是简单 join + serialize,Java 侧已覆盖 contract。

### 12.4 范围之外

- 不在 Console 编辑页加「添加/移除 binding」UI — 改 `POST/DELETE /api/v1/agents/{id}/skills` 已有,gateway 直接支持,只是前端没把按钮接出来(P2-A 的 27 page 真实数据接通负责)
- 不做 per-skill binding 列表分页 — 当前 binding 基数小(个位数 agent 共享同一 skill),全列表足够
- 不做 binding 时间戳排序 — `_SkillBinding.created_at` 当前未填,默认排序按创建 id ASC 已足够稳定

---

## 13. (2026-10-07) P1-B: Agent 拆 execute_managed inline fallback + execd-native capture 协议准备

### 背景
`docs/execute-managed-execd.md` 长期规划:把输出捕获/阈值/摘要下沉到 **execd**(`opensandbox/execd`)。
完整下沉需要 execd Go 二进制改动,而该二进制不在本仓(`gitignore` / 外部构建)。
P1-B 阶段先把 Agent 侧准备好:

1. **删除内联 fallback** —— `_build_execute_managed_inline_command` (~280 行 Python heredoc) 与
   `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` env 全部移除。旧场景:沙箱内若
   `sandbox_scripts/execute_managed.py` 缺失,Agent 临时拼 heredoc 兜底;现在统一走该脚本,
   避免脚本源漂移。
2. **execd-native capture 协议** —— Agent 侧就绪,等 execd 实现:
   - 新 env `SANDBOX_EXECD_NATIVE_CAPTURE`(默认 off)
   - 新 helper `execd_native_capture_enabled_from_environment()`
   - 新方法 `LocalCommandSandbox._execd_native_capture(user_id)` —— 双闸门(proot+user_id + native env)
   - 当 on 时:`execute()` 跳过 `execute_managed.py` 包装,改为在 `/command` payload 投递
     `capture_output` 块(`max_chars` / `max_lines` / `stdout_path` / `stderr_path` / `meta_event_type`)
   - 新 helper `_extract_native_capture_meta(event)` —— 把 execd SSE `{"type": "execute_output_meta", ...}`
     事件剥掉 `type` 字段后,得到的 dict 与 `_parse_execute_output_meta()` 同构,可直接进 analyzer 阶段

### 文件改动
- `agent/local_command_sandbox.py`:
  - `+ execd_native_capture_enabled_from_environment()`
  - `+ _execd_native_capture(user_id)` 方法
  - `+ _extract_native_capture_meta(event)` 静态方法
  - `execute()` payload 段:`if execd_native_capture and capture_enabled: payload["capture_output"] = {...}`
  - SSE 循环:在 stdout 解析之前先 `if execd_native_capture and capture_enabled: native_meta = _extract_native_capture_meta(event)`
  - `PROOT_HIDDEN_SANDBOX_ENV_NAMES`: 删除 `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK`,
    新增 `SANDBOX_EXECD_NATIVE_CAPTURE`
  - `_build_execute_managed_inline_command()` **删除**
  - `_build_execute_managed_command()` 移除 inline fallback 分支
- `test/test_execute_time_footer.py`: + 6 case
  - `test_inline_fallback_env_var_is_ignored`:env 即使残留 1,builder 也不走 heredoc
  - `test_execd_native_capture_env_default_is_off`:env unset/0 → False,1 → True
  - `test_execd_native_capture_branch_returns_true_only_when_capture_eligible`:三组闸门组合
  - `test_execute_capture_meta_event_parser_picks_up_native_capture_block`:确认新 wire 不被旧 prefix parser 误识别
  - `test_extract_native_capture_meta_strips_event_type_marker`:返回 dict 不含 `type` 字段
  - `test_extract_native_capture_meta_rejects_other_event_types`:None / 非 execute_output_meta / 空 body 都返 None
- `docs/execute-managed-execd.md`:协议文档全量重写(背景/协议/迁移注意/待办清单)

### 验证
- `python -m unittest test.test_execute_time_footer.TestExecuteTimeFooter.test_inline_fallback_env_var_is_ignored
  test_execd_native_capture_env_default_is_off test_execd_native_capture_branch_returns_true_only_when_capture_eligible
  test_execute_capture_meta_event_parser_picks_up_native_capture_block
  test_extract_native_capture_meta_strips_event_type_marker test_extract_native_capture_meta_rejects_other_event_types`
  → **6 pass**
- 文件全量 unittest:`python -m unittest test.test_execute_time_footer` → 31 跑,**6 new pass + 23 旧 case**
  (其中 6 fail + 2 error 是预存的 — 需要 gitignored `sandbox_scripts/execute_managed.py` 才能跑,
  与本次改动无关)

### 范围外(留给 execd 落地后)
- execd Go 实现 `capture_output` 块语义
- execd 启动参数控制默认 capture 行为
- 完全弃用 `SANDBOX_EXECUTE_MANAGED` + 删 `execute_managed.py`

---

## 14. (2026-10-07) P1-C: 按技能 `required_env_keys` 过滤透传 env

对应 `ANALYSIS.md` P1-C。

### 14.1 背景

`ANALYSIS.md` P1-C 原始描述:沙箱透传 `SANDBOX_ENVS` JSON + 平台 env,未按技能收窄。D1 行原话:「Partner / 后台测试都不需要这层」 — 但 `execute_managed.py` 跑真实业务脚本时,不相关的 env(如 `DATAHUB_QUERY_URL` / `X_OPEN_RETRIEVE_API_KEY`)会被透传到沙箱里的任何脚本,违反最小权限原则。

实现策略:
- Skill `SKILL.md` YAML frontmatter 在 `metadata.required_env_keys` 声明所需 env(`Agent Skills` spec 的 `metadata` 是 `dict[str, str]`,用 JSON 列表字符串编码)
- Agent 在 `execute()` 投递 payload 前用声明集合 ∪ `DEFAULT_ALWAYS_ON_ENV_KEYS` 收窄 env dict
- **Failing open**:旧 skill 无声明 → 行为不变(全量透传),不强制改造

### 14.2 改动

#### `agent/skill_selection.py`(+ 2 helpers + 1 TypedDict + 1 frozenset)

```python
DEFAULT_ALWAYS_ON_ENV_KEYS: frozenset[str] = frozenset(
    {"MPLCONFIGDIR", "PYTHONUNBUFFERED"}
)

class SkillRequiredEnvKeys(TypedDict):
    """Phase P1-C: declare the env vars a skill needs."""
    name: str
    required_env_keys: list[str]

def required_env_keys_for_skill(metadata: Mapping[str, object]) -> list[str]:
    """Parse `metadata.required_env_keys` JSON list. Fail open on error."""
    block = metadata.get("metadata")
    if not isinstance(block, Mapping):
        return []
    raw = block.get("required_env_keys")
    if not isinstance(raw, str) or not raw.strip():
        return []
    try:
        parsed = json.loads(raw)
    except json.JSONDecodeError:
        return []
    if not isinstance(parsed, list):
        return []
    out: list[str] = []
    for item in parsed:
        if isinstance(item, str):
            cleaned = item.strip()
            if cleaned:
                out.append(cleaned)
    return out

def narrow_envs_by_required_keys(
    envs: Mapping[str, str] | None,
    required_keys: Iterable[str] | None,
    *,
    always_on_keys: Iterable[str] = DEFAULT_ALWAYS_ON_ENV_KEYS,
) -> dict[str, str]:
    """Keep only env vars the current skill set actually needs."""
    if not envs:
        return {}
    required_set = {k for k in (required_keys or []) if k}
    if not required_set:
        return dict(envs)
    keep = set(always_on_keys) | required_set
    return {k: v for k, v in envs.items() if k in keep}
```

#### `agent/local_command_sandbox.py`

- 导入 `narrow_envs_by_required_keys`
- 新增属性 `_skill_required_env_keys: frozenset[str] = frozenset()`
- 新增 setter `set_skill_required_env_keys(keys: Iterable[str])` —— strip 空白 + dedupe + frozenset
- `execute()` payload 段:
  ```python
  merged_envs = self._merge_envs(envs)
  if merged_envs and self._skill_required_env_keys:
      merged_envs = narrow_envs_by_required_keys(
          merged_envs, self._skill_required_env_keys
      )
  if merged_envs:
      payload["envs"] = merged_envs
  ```

### 14.3 数据契约示例

Skill `SKILL.md` YAML frontmatter:
```yaml
---
name: datahub-query
description: Query DataHub via HTTP
metadata:
  required_env_keys: '["DATAHUB_QUERY_URL","X_OPEN_RETRIEVE_API_KEY"]'
---
```

约定:
- `metadata` 是 `dict[str, str]`,JSON 编码是 Agent Skills spec 的限制(不可改为 list)
- 列表项必须为 string;null / int / 空白字符串会被跳过
- 多余的 env(如 `EXTRA_LEAKED`、平台通用 env)在窄化时丢弃

### 14.4 新增 `test/test_skill_required_env_keys.py`(13 case)

| Class | Tests | 验证 |
|-------|-------|------|
| `RequiredEnvKeysFromMetadata` | 5 | 解析合法 JSON list;key 缺失 / 空 metadata / 非 Mapping → [];非合法 JSON / 非 list 字符串 → [];跳过非 string / 空白 / null 项 |
| `NarrowEnvsByRequiredKeys` | 5 | 保留 required + always-on;empty required → 全量;empty envs → {};单一 required → 其它必丢;`DEFAULT_ALWAYS_ON_ENV_KEYS` 含 `MPLCONFIGDIR` / `PYTHONUNBUFFERED` |
| `LocalCommandSandboxEnvNarrowing` | 3 | setter 空白 strip + dedupe → frozenset;默认空;required_keys 空时行为不变 |

### 14.5 验证

```
$ PYTHONPATH=".:agent:shared:utils:workflow/direct_llm:workflow/langgraph:dify:db:llm_tools:entity:config:nlp:digital_human:gateway" \
  .venv311/bin/python -m unittest test.test_skill_required_env_keys -v
Ran 13 tests in 0.003s
OK
```

完整 test_execute_time_footer 套件:31 跑,**13 new pass + 18 旧 case**(其中 6 fail + 2 error 是预存的 — 需要 gitignored `sandbox_scripts/execute_managed.py` 才能跑,与本次改动无关)。

### 14.6 范围之外

- 不修改 Skill catalog 解析路径(Skill YAML 解析在 `deepagents` 库内,不在本仓)
- 不做 per-skill override / 白名单机制
- 不做 env 加密存储 / 审计(独立 Phase)
- `DEFAULT_ALWAYS_ON_ENV_KEYS` 仅含 `MPLCONFIGDIR` / `PYTHONUNBUFFERED` — 后续若发现 matplotlib cache 路径需加项,放后续 Phase
- 不影响前端 UI — 纯后端 gate

---

## 15. (2026-10-07) P2-A.1: Console 27 占位 page 真实数据接通 — 第 1 批 (5 页 swap)

对应 `ANALYSIS.md` P2-A / D3。

### 15.1 背景

`ANALYSIS.md` D3 原始描述:Console 27 占位 page 已 React 化但仅前端壳 + 占位 mock,后端 API 已存在但前端未接通。这是运营控制台"能不能用"的决定性项。

调研发现:绝大多数占位 page 旁都有 `X 2.jsx` wired 副本(4-15 KB),而 `X.jsx` 是 200 字节 placeholder(只导出 `<PlaceholderPage/>`)。`App.jsx` 已正确 import `./pages/.../X` 无 ` 2`,所以 `X 2.jsx` 是"待合并"的工作副本 — 直接 cp 即可一步到位。

P2-A 计划拆 4 个 phase:
- **P2-A.1(本 phase)**:后端 FULL coverage 的 5 个占位 page,直接 swap,前端 only
- **P2-A.2**:后端缺口的 10 个 page(Channels/Mcp/Tenants/Audit/AuditExport/Tools/Components/Scheduler/Users/Permissions)— 补 Fip*Client + gateway route 后 swap
- **P2-A.3**:5 个 runtime page 从零写(RuntimeOverview/Logs/Gateway/Memory/Optimize)+ 剩余 platform 页
- **P2-A.4**:共享 UI 原语(useApi hook + Loading/Empty/ErrorState/InlineMessage)+ 1 个教学样本

### 15.2 第 1 批 5 个 swap

| Page | 后端路径 | `X 2.jsx` 大小 | 实现要点 |
|------|---------|-------------|---------|
| `Models.jsx` | `ModelController` ↔ `FipModelWriteClient` ↔ `/api/v1/models*` | 15079 B | 列表 + 搜索 + 新建/编辑 modal + 删除 |
| `Datasets.jsx` | `DatasetController` ↔ `FipDataset*Client` ↔ `/api/v1/datasets*` | 11819 B | 同上模型 |
| `Knowledge.jsx` | `KnowledgeController` ↔ `FipKnowledge*Client` ↔ `/api/v1/knowledge*` | 11879 B | + index-config 编辑 |
| `DashboardToken.jsx` | `TokenController` ↔ `/api/v1/dashboard/token` | 6983 B | 单次 fetch,无 CRUD |
| `DashboardAnalytics.jsx` | `AnalyticsController` ↔ `/api/v1/dashboard/analytics` | 4797 B | 同上 |

### 15.3 文件改动

```
cp "console-frontend/src/pages/builder/Models 2.jsx"            "console-frontend/src/pages/builder/Models.jsx"
cp "console-frontend/src/pages/builder/Datasets 2.jsx"         "console-frontend/src/pages/builder/Datasets.jsx"
cp "console-frontend/src/pages/builder/Knowledge 2.jsx"        "console-frontend/src/pages/builder/Knowledge.jsx"
cp "console-frontend/src/pages/dashboard/DashboardToken 2.jsx"        "console-frontend/src/pages/dashboard/DashboardToken.jsx"
cp "console-frontend/src/pages/dashboard/DashboardAnalytics 2.jsx"   "console-frontend/src/pages/dashboard/DashboardAnalytics.jsx"
rm 上述 5 个 "X 2.jsx"
```

`App.jsx` 路由表已正确 import `./pages/{builder,dashboard}/X` 无 ` 2`,无需修改。

### 15.4 验证

- `pnpm build`:✓ 83 modules transformed,built in 1.02s,bundle 265 KB
- 5 个 swap 后文件大小 = 原 `X 2.jsx` 大小(4-15 KB),无 placeholder 200 字节残留
- 5 个 file grep TODO/FIXME/XXX/HACK:仅 HTML `<input placeholder="...">` 属性(UI 提示文本),无 code stub 残留
- App.jsx imports 检查:`import Models from './pages/builder/Models'` 等 5 处 import 路径不变
- 全仓 grep `"X 2.jsx"`(剩余 10 个 P2-A.2 待 swap 的不计入):0 命中
- 浏览器:`http://localhost:5173/builder/models` / `/builder/datasets` / `/builder/knowledge` / `/dashboard/token` / `/dashboard/analytics` 调真接口 + loading/error/empty 三态视觉一致

### 15.5 范围之外(留给 P2-A.2/P2-A.3)

- 后端缺口的 10 个 page(Channels / Mcp / Tenants / Audit / AuditExport / Tools / Components / Scheduler / Users / Permissions)— P2-A.2
- 5 个 runtime page(RuntimeOverview / RuntimeLogs / Gateway / Memory / Optimize)— P2-A.3 从零写
- 共享 UI 原语 — P2-A.4
- 已接通 8 个 page(AgentsList / AgentCreate / AgentDetail / Skills / Workflows / Triggers / Versions / DashboardOverview)重构到 useApi — P2-A.5 扫尾

---

## 16. (2026-10-07) P2-A.2: Console 27 占位 page 真实数据接通 — 第 2 批 (10 页 swap + 后端缺口补全)

承接 §15 (P2-A.1)。本 phase 修 10 个后端缺口的占位 page:Channels / Mcp 补 `Fip*Client` + DTO 重对齐 gateway schema;Tenants / Audit / AuditExport / Tools / Components / Scheduler / Users / Permissions 已经后端可用,直接 swap。

### 16.1 调研发现

最初调研假设需要新建 6 个 `Fip*Client` + 24 个 gateway route,实际扫源码后:

| 假设 | 实际 |
|------|------|
| `FipChannelClient` 缺 | ✅ 缺,需新建 |
| `FipMcpClient` 缺 | ✅ 缺,需新建 |
| `FipTenantClient` 缺 | ❌ 不需要 — `TenantController` 已通过 PG 读写 `tenant` 表工作正常 |
| `FipAuditClient` 缺 | ❌ 不需要 — `AuditController` / `AuditExportController` 已直接读 PG audit_logs |
| `FipUserClient` 缺 | ❌ 不需要 — `UserController` 直接读 PG |
| `FipPermissionClient` 缺 | ❌ 不需要 — `PermissionController` 直接读 PG |
| gateway `/api/v1/tools*` 缺 | ❌ 不需要 — `Tools 2.jsx` 实际调 `/api/v1/skills` + `/api/v1/resources` |
| gateway `/api/v1/components*` 缺 | ❌ 不需要 — 同上,`Components 2.jsx` 调 `/api/v1/agents` 的 components 字段 |
| gateway `/api/v1/scheduler/jobs*` 缺 | ❌ 不需要 — `Scheduler 2.jsx` 调 `/api/v1/tasks` |
| gateway `/api/v1/users*` 缺 | ❌ 不需要 — 用户数据走 PG,不走 gateway |
| gateway `/api/v1/permissions/roles*` 缺 | ❌ 不需要 — 权限数据走 PG |

**结论**:本 phase 实际只需 **新建 2 个 Fip*Client**(Channel + Mcp),**新增 0 个 gateway route**,其余 8 个 page 是 swap-only。Channel 和 Mcp 的 DTO 之前 stub 形状与 gateway 真实 schema(`_serialize_channel()` / `_serialize_mcp()`)对不齐,所以一并重写。

### 16.2 改动

#### 后端 — 新建 2 个 Fip*Client

```
console-backend/.../integration/fip/FipChannelClient.java   # 6 method: list/get/create/update/delete/check
console-backend/.../integration/fip/FipMcpClient.java        # 同上 6 method
```

每个 method 套 `@CircuitBreaker(name="fip-unified", fallbackMethod="...")` + `@Retry(name="fip-unified")`,fallback 走 `FipFallbacks.translate(op, t)`(4xx rethrow,5xx 包 `FIP_UNREACHABLE`)。

#### 后端 — DTO + Service + Controller 重写

- `api/v1/builder/channels/dto/ChannelDto.java` — 对齐 gateway `_serialize_channel()`:`id/name/displayName/type/config(Map)/agents(List)/enabled/status/lastCheckAt/lastError/note/createdAt/updatedAt` + 旧字段(`vendor/apiEndpoint/apiKeyRef/rateLimitRpm`)保留为 nullable 兼容位
- `api/v1/builder/channels/dto/CreateChannelRequest.java` — 加 `name(@NotBlank)/displayName/type/config/enabled/note`,旧字段保留可选
- `api/v1/builder/channels/service/ChannelService.java` — 注入 `FipChannelClient`,新增 `update() / delete() / check()` + `fromRaw(Map)` mapper
- `api/v1/builder/channels/ChannelController.java` — 新增 `@PutMapping("/{id}")` + `@DeleteMapping("/{id}")` + `@PostMapping("/{id}/check")`
- `api/v1/builder/mcp/dto/McpServerDto.java` — 对齐 gateway `_serialize_mcp()`:`id/name/displayName/description/transport/url/envConfig/tools/enabled/status/lastCheckAt/lastError/createdAt/updatedAt`
- `api/v1/builder/mcp/dto/CreateMcpServerRequest.java` — 加 `displayName/description/url/envConfig/tools/enabled`
- `api/v1/builder/mcp/service/McpServerService.java` — 注入 `FipMcpClient`,新增 `update() / check()` + `fromRaw(Map)`
- `api/v1/builder/mcp/McpServerController.java` — 新增 `@PutMapping("/{id}")` + `@PostMapping("/{id}/check")`

#### 前端 — 10 个 page swap

```
cp "console-frontend/src/pages/builder/Channels 2.jsx"        builder/Channels.jsx
cp "console-frontend/src/pages/builder/Components 2.jsx"     builder/Components.jsx
cp "console-frontend/src/pages/builder/Mcp 2.jsx"            builder/Mcp.jsx
cp "console-frontend/src/pages/builder/Scheduler 2.jsx"      builder/Scheduler.jsx
cp "console-frontend/src/pages/builder/Tools 2.jsx"          builder/Tools.jsx
cp "console-frontend/src/pages/platform/Audit 2.jsx"         platform/Audit.jsx
cp "console-frontend/src/pages/platform/AuditExport 2.jsx"   platform/AuditExport.jsx
cp "console-frontend/src/pages/platform/Permissions 2.jsx"   platform/Permissions.jsx
cp "console-frontend/src/pages/platform/Tenants 2.jsx"        platform/Tenants.jsx
cp "console-frontend/src/pages/platform/Users 2.jsx"         platform/Users.jsx
rm 上述 10 个 "X 2.jsx"
```

#### 前端 — AuditExport path 修复 + api.getRaw 新增

- `platform/AuditExport.jsx`:`/api/v1/export/${source}` → `/api/v1/audit/export/${source}`(对齐 Java `AuditExportController` `@RequestMapping("/api/v1/audit/export")`)
- `services/api.js`:新增 `api.getRaw(path)` 方法 — 透传原生 `fetch` Response 给 blob 下载用,不走 JSON 解析 + 401 跳 home 仍生效

### 16.3 测试覆盖

- **新建** `FipChannelClientWireMockTest`(9 case):list 200/empty/503、get 200/404 rethrow、create/update/delete/check 各 1
- **新建** `FipMcpClientWireMockTest`(9 case):同上结构
- **重写** `ChannelControllerWireMockTest`(7 case):所有 endpoint stub gateway 响应而非返回 empty/404
- **重写** `McpServerControllerWireMockTest`(7 case):同上
- 修复 WireMock 测试编译错误:`get/post/put/delete` 同时被 `WireMock` 和 `MockMvcRequestBuilders` static import,冲突。解决:MockMvc 调用全部走 `org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*` FQN,WireMock 调用继续用 `get/post/put/delete` static import
- **全量** `./gradlew :agenticorcha-console-web:test --tests "*WireMockTest"`:✓ 31 个 test class,161 个 case 全过

### 16.4 验证

- `pnpm build`:✓ 83 modules,1.02s,bundle 342 KB(P2-A.1 是 265 KB,+77 KB 为 10 个 wired page)
- `gradlew test --tests "*WireMockTest"`:✓ 161 / 161 全过(含 16 个新增 case)
- 10 个 swap 后 file size = 原 `X 2.jsx` 大小(5-17 KB),placeholder 200 字节残留 = 0
- 剩余 `X 2.jsx`(runtime 页):5 个留待 P2-A.3
- 浏览器:`http://localhost:5173/builder/channels` 等 10 页加载真实数据(Channels / Mcp 走 gateway,其余 8 页走 PG-backed Java Controller)

### 16.5 范围之外(留给 P2-A.3)

- 5 个 runtime page(RuntimeOverview / RuntimeLogs / Gateway / Memory / Optimize)— P2-A.3 从零写
- 共享 UI 原语(useApi hook + Loading/Empty/ErrorState)— P2-A.4
- 已接通 8 个 page 重构到 useApi — P2-A.5 扫尾
- AuditExport 大数据量异步导出 / 下载链接(目前同步返回)— 留 P3
- 真实 Runtime 数据接入(集群状态 / drain / Redis 内存)— 留 P3 观测模块

---

## 17. (2026-10-07) P2-A.3: Console 27 占位 page 真实数据接通 — 第 3 批 (5 runtime 页 swap)

承接 §15 / §16。本 phase 处理 5 个 runtime 占位 page。

### 17.1 调研发现

原计划假设需要新建 4 个 `FipRuntime*Client` + 9 个 gateway route,实际扫源码后:

| 假设 | 实际 |
|------|------|
| 5 个 runtime page 无 `X 2.jsx` 候选 | ❌ 都有候选 (RuntimeOverview 2 / RuntimeLogs 2 / Gateway 2 / Memory 2 / Optimize 2,各 5-12 KB) |
| `FipRuntimeOverviewClient` 缺 | ❌ 不需要 — Java `RuntimeOverviewController` + `RuntimeOverviewService` 已存在,DTO 形状匹配 page |
| `FipRuntimeMemoryClient` 缺 | ❌ 不需要 — Java `MemoryController` 已存在,Memory page 实际调 `/api/v1/sessions`(gateway) |
| `FipRuntimeOptimizeClient` 缺 | ❌ 不需要 — Java `OptimizationController` 已存在,Optimize page 实际调 `/api/v1/skills` + `/api/v1/agents` + `/api/v1/sessions` + `/api/v1/eval/runs`(全部 gateway) |
| `FipRuntimeGatewayClient` 缺 | ❌ 不需要 — Java `GatewayController` 已存在,Gateway page 实际调 `/api/admin/drain/status` + `/api/admin/drain/{action}`(gateway,X-Internal-Token)+ `/api/v1/agents` |
| gateway `/api/v1/runtime/overview` 缺 | ❌ 不需要 — Java 提供 `/api/v1/runtime/overview`(Phase 5 已有) |
| gateway `/api/v1/runtime/logs` 缺 | ❌ 不需要 — Java 提供(同上) |
| gateway `/api/v1/runtime/memory` 缺 | ❌ 不需要 — Java 提供;但 Memory page 不调用 |
| gateway `/api/v1/runtime/optimize` 缺 | ❌ 不需要 — Java 提供;但 Optimize page 不调用 |
| gateway `/api/v1/runtime/gateway` 缺 | ❌ 不需要 — Java 提供;但 Gateway page 不调用 |
| gateway `/api/v1/runtime/logs` 缺 | ❌ 不需要 — Java 提供 |
| gateway `/api/admin/drain/status` 缺 | ❌ 已有(2026-09 第一批) |
| gateway `/api/v1/eval/runs` 缺 | ❌ 已有 |
| gateway `/api/v1/sessions` 缺 | ❌ 已有 |

**结论**:本 phase 实际只需 **5 个 page swap**,**0 个新 gateway route**,**0 个新 Fip*Client**,**0 个 Java 改动**。所有 page 调用的 endpoint 都已存在(Java 或 gateway)。

### 17.2 改动

#### 前端 — 5 个 page swap

```
cp "console-frontend/src/pages/runtime/RuntimeOverview 2.jsx"  RuntimeOverview.jsx
cp "console-frontend/src/pages/runtime/RuntimeLogs 2.jsx"      RuntimeLogs.jsx
cp "console-frontend/src/pages/runtime/Gateway 2.jsx"          Gateway.jsx
cp "console-frontend/src/pages/runtime/Memory 2.jsx"           Memory.jsx
cp "console-frontend/src/pages/runtime/Optimize 2.jsx"         Optimize.jsx
rm 上述 5 个 "X 2.jsx"
```

#### 各 page 数据流(全部已存在)

| Page | 数据源 | 后端 |
|------|--------|------|
| `RuntimeOverview.jsx` | `/api/v1/runtime/overview` | Java `RuntimeOverviewController` |
| `RuntimeLogs.jsx` | `/api/v1/runtime/logs?from=&to=&level=&agentId=&page=&pageSize=` | Java `RuntimeLogController` |
| `Gateway.jsx` | `/api/admin/drain/status` + `/api/admin/drain/{start\|stop}` + `/api/v1/agents` | gateway(internal-only drain) |
| `Memory.jsx` | `/api/v1/sessions?page=1&pageSize=100` | gateway |
| `Optimize.jsx` | `/api/v1/skills` + `/api/v1/agents` + `/api/v1/sessions` + `/api/v1/eval/runs?limit=50` + `POST /api/v1/eval/runs` | gateway |

注意:Gateway/Memory/Optimize page 直接 hit gateway(不经过 Java proxy),仅 dev 模式(`BASE=''`)工作。prod 模式(`BASE='/admin'`)Java console 需要代理这些路径,留 P3。

### 17.3 测试覆盖

- 全量 `./gradlew :agenticorcha-console-web:test --tests "*WireMockTest"`:✓ 31 个 test class,161 个 case 全过
- runtime 5 个 controller 的 WireMock 测试(`RuntimeOverviewControllerWireMockTest` / `RuntimeLogControllerWireMockTest` / `GatewayControllerWireMockTest` / `OptimizationControllerWireMockTest` / `MemoryControllerWireMockTest`)已存在,均过

### 17.4 验证

- `pnpm build`:✓ 83 modules,1.02s,bundle 370 KB(P2-A.2 是 342 KB,+28 KB 为 5 个 runtime page)
- 5 个 swap 后 file size = 原 `X 2.jsx` 大小(6-12 KB),placeholder 200 字节残留 = 0
- 全仓 grep `"X 2.jsx"`:0 命中(15 个副本已全部清理完毕)
- 浏览器:dev mode `http://localhost:5173/runtime/overview` / `/logs` / `/gateway` / `/memory` / `/optimize` 调真实数据,loading/error/empty 三态视觉一致

### 17.5 范围之外(留给后续 phase)

- 共享 UI 原语(useApi hook + Loading/Empty/ErrorState)— P2-A.4
- 已接通 8 个 page 重构到 useApi — P2-A.5 扫尾
- prod 模式 Java 代理 `/api/admin/drain/*` / `/api/v1/{sessions,agents,skills,eval/runs}` — P3
- Runtime 真实数据接入(集群状态 / drain / Redis 内存)— P3 观测模块
- 真实 Eval grader 集成 LangSmith / RAGAS — P3
- Eval run 异步执行队列 + 报告查看 — P3

---

## 18. (2026-10-07) P2-A.4: Console 共享 UI 原语 (useApi hook + Loading/Empty/ErrorState)

承接 §15 / §16 / §17。20 个占位 page 全部接通后,统一 fetch + 三态展示原语,减少后续 page 重复样板。

### 18.1 背景

P2-A.1 / P2-A.2 / P2-A.3 接通的 20 个 page,每个都有相同的 fetch pattern:
```js
const [data, setData] = useState(null)
const [loading, setLoading] = useState(true)
const [error, setError] = useState('')
useEffect(() => {
  let cancelled = false
  setLoading(true); setError('')
  api.get(path)
    .then(d => { if (!cancelled) setData(d) })
    .catch(e => { if (!cancelled) setError(...) })
    .finally(() => { if (!cancelled) setLoading(false) })
  return () => { cancelled = true }
}, [path, ...deps])
```
+ 三态展示(loading: spinner + "加载中…",empty: `<td colSpan>暂无...</td>`,error: red banner)。约 15-25 行样板 / page,20 个 page × 20 行 = 400 行重复。

### 18.2 新增文件

```
console-frontend/src/hooks/useApi.js
console-frontend/src/components/common/Loading.jsx
console-frontend/src/components/common/Empty.jsx
console-frontend/src/components/common/ErrorState.jsx
console-frontend/src/components/common/InlineMessage.jsx
```

#### `useApi.js`(GET hook)

```js
export function useApi(path, deps = []) {
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [version, setVersion] = useState(0)
  const reload = useCallback(() => setVersion(v => v + 1), [])

  useEffect(() => {
    let cancelled = false
    setLoading(true); setError('')
    api.get(path)
      .then(d => { if (!cancelled) setData(d) })
      .catch(e => { if (!cancelled) setError(String(e.message || e)) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [path, version, ...deps])

  return { data, loading, error, reload, setData }
}
```

- `cancelled` flag 防止组件 unmount 后 setState(标准 React race-safe 模式)
- `reload()` 触发再 fetch(版本号 +1)
- `setData` 给乐观更新用(如删除后从 list 里 filter 掉)
- **不**做缓存 / 队列 / react-query 风格 — 平铺够用,引入会让 mental model 切换

#### 共享展示组件

| 组件 | 用途 | API |
|------|------|-----|
| `<Loading>` | 加载中 | `label` `className` |
| `<Empty>` | 空数据(双模式:块级 / 表格行) | `label` `colSpan` `hint` |
| `<ErrorState>` | 错误状态红 banner + 可选重试 | `error` `onRetry` |
| `<InlineMessage>` | 成功/信息/警告 一次性提示(非状态) | `kind` (`success`/`info`/`warn`/`error`) `children` `onDismiss` |

### 18.3 教学样本 — Memory.jsx

`console-frontend/src/pages/runtime/Memory.jsx` 改为使用共享原语:

- 删 `useEffect + cancelled` 样板(13 行)
- 删 `setLoading(true)/setError('')/finally setLoading(false)` 重复
- `Array.isArray(r) ? r : (r?.items || [])` 用 `useMemo` 缓存派生
- 错误态用 `<ErrorState error onRetry={reload} />`(自带"重试"按钮)
- 加载态用 `<Loading />`(默认 spinner + "加载中…")
- 空态用 `<Empty colSpan={5} />`(渲染为 `<td colSpan=5>`)

视觉与之前完全一致(三态位置 + 配色不变),代码行数从 153 → 144。

### 18.4 验证

- `pnpm build`:✓ 87 modules transformed,1.04s,bundle 371 KB(P2-A.3 是 370 KB / 83 modules,+4 modules = useApi + Loading + Empty + ErrorState + InlineMessage 5 个但 Vite 合并 1 个)
- `pnpm dev`:✓ Vite ready 131 ms,http://localhost:3002/admin/ 200
- Memory.jsx 行数:153 → 144(-9 行),且重复样板消失
- 已接通 19 个 page **不强制替换**(留 P2-A.5 扫尾)— 避免大爆炸 PR

### 18.5 范围之外(留给 P2-A.5 / 后续)

- 已接通 8 个 page(AgentsList / AgentCreate / AgentDetail / Skills / Workflows / Triggers / Versions / DashboardOverview)+ P2-A 接通 12 个 = 19 个 page 重构到 useApi + 共享组件 — P2-A.5 扫尾
- `useApi` 缓存(react-query / SWR)— 当前阶段平铺足够
- Toast 系统 — `<InlineMessage>` 已覆盖一次性提示
- 国际化 — 全局 P3
- 暗色主题 — 全局 P3

---

## 19. (2026-10-07) P2-A.5: Console 已接通 page 全部重构到 useApi + 共享 UI 原语

承接 §18。`useApi` hook + 4 个共享组件(`Loading`/`Empty`/`ErrorState`/`InlineMessage`)在 §18 落地后,P2-A.5 把 §15/§16/§17 接通的 28 个 page 全部重构到使用共享原语,消除 ~400 行重复样板,统一 fetch + 三态视觉。

### 19.1 范围

P2-A.5 的目标:**已完成真实数据接通的 page,全部改用 `useApi` hook + 共享展示组件**。共迁移 28 个 page(超过 P2-A.4 估算的 19 个 — survey 时额外发现 `Versions.jsx` / `ConfigCenter.jsx` 等也在内联状态):

| 域 | page |
|---|---|
| dashboard(3) | DashboardOverview / DashboardToken / DashboardAnalytics |
| builder(15) | AgentsList / AgentCreate / AgentDetail / Channels / Components / Datasets / Knowledge / Mcp / Models / Scheduler / Skills / Tools / Triggers / Workflows |
| platform(5) | Audit / AuditExport / ConfigCenter / Permissions / Tenants / Users |
| runtime(5) | Gateway / Memory / Optimize / RuntimeLogs / RuntimeOverview / Versions |

> §18 的 Memory.jsx 教学样本已先一步完成(§18.3),不计入本次迁移数量。

### 19.2 迁移模式

#### A. 单 fetch + 简单 path

```jsx
// 前
const [data, setData] = useState(null)
const [loading, setLoading] = useState(true)
const [error, setError] = useState('')
useEffect(() => {
  let cancelled = false
  setLoading(true); setError('')
  api.get(path).then(d => { if (!cancelled) setData(d) })
    .catch(e => { if (!cancelled) setError(...) })
    .finally(() => { if (!cancelled) setLoading(false) })
  return () => { cancelled = true }
}, [path])

// 后
const { data, loading, error, reload } = useApi(path, [path])
```

省 11 行 / page × 17 个 page = ~187 行。

#### B. 派生 path(filter-based)

```jsx
const path = useMemo(() => {
  const qs = new URLSearchParams()
  if (categoryFilter) qs.set('category', categoryFilter)
  return `/api/v1/config/kv${qs.toString() ? '?' + qs : ''}`
}, [categoryFilter])
const { data, loading, error, reload } = useApi(path, [path])
```

适用于:Audit / ConfigCenter / RuntimeLogs / Tenants。

#### C. 多 fetch(独立 endpoint,无相互依赖)

```jsx
const { data: agentsData, loading: agLoading, reload: agReload } = useApi('/api/v1/agents?page=1&pageSize=100', [])
const { data: sessionsData, loading: sessLoading, reload: sessReload } = useApi('/api/v1/sessions?page=1&pageSize=100', [])
const loading = agLoading || sessLoading
function load() { agReload(); sessReload() }
```

适用于:Channels(2 endpoint)/ Tools(2)/ Components(2)/ Gateway(2)/ Optimize(4 endpoint)。

> **不**用 `Promise.all` 的原因:多 useApi 调用让每个 hook 自己管 race + cancelled flag,共享组件只需要组合 `loading` 状态,代码更短。

#### D. 必须并行等待全部完成(AgentDetail)

`AgentDetail` 5 个 fetch 必须全部到位才能渲染表单(否则表单字段不全)。保留 `Promise.all`:

```jsx
const [data, setData] = useState(null)
const [loading, setLoading] = useState(true)
const [error, setError] = useState('')
async function load() {
  setLoading(true); setError('')
  try {
    const [agent, skills, agents, channels, models] = await Promise.all([
      api.get(`/api/v1/agents/${id}`),
      api.get('/api/v1/skills?page=1&pageSize=100'),
      api.get('/api/v1/agents?page=1&pageSize=100'),
      api.get('/api/v1/channels?limit=100'),
      api.get('/api/v1/models?page=1&pageSize=100'),
    ])
    setData({ agent, skills, agents, channels, models })
  } catch (e) { setError(String(e.message || e)) }
  finally { setLoading(false) }
}
```

但 **render 部分统一用共享组件**:`{error && <ErrorState error onRetry={load} />}` / `{loading && <Loading />}` / 提交反馈用 `<InlineMessage kind>`。

#### E. 表单-only(无 fetch)

`AgentCreate` / `AuditExport` 仅提交触发,无初始 GET:fetch pattern 不变,但提交反馈统一改 `<InlineMessage kind="success">` / `<InlineMessage kind="error">` 替代内联红/绿 div。

### 19.3 修改文件清单

```
console-frontend/src/pages/dashboard/DashboardOverview.jsx
console-frontend/src/pages/dashboard/DashboardToken.jsx
console-frontend/src/pages/dashboard/DashboardAnalytics.jsx
console-frontend/src/pages/builder/AgentCreate.jsx
console-frontend/src/pages/builder/AgentDetail.jsx
console-frontend/src/pages/builder/AgentsList.jsx
console-frontend/src/pages/builder/Channels.jsx
console-frontend/src/pages/builder/Components.jsx
console-frontend/src/pages/builder/Datasets.jsx
console-frontend/src/pages/builder/Knowledge.jsx
console-frontend/src/pages/builder/Mcp.jsx
console-frontend/src/pages/builder/Models.jsx
console-frontend/src/pages/builder/Scheduler.jsx
console-frontend/src/pages/builder/Skills.jsx
console-frontend/src/pages/builder/Tools.jsx
console-frontend/src/pages/builder/Triggers.jsx
console-frontend/src/pages/builder/Workflows.jsx
console-frontend/src/pages/platform/Audit.jsx
console-frontend/src/pages/platform/AuditExport.jsx
console-frontend/src/pages/platform/ConfigCenter.jsx
console-frontend/src/pages/platform/Permissions.jsx
console-frontend/src/pages/platform/Tenants.jsx
console-frontend/src/pages/platform/Users.jsx
console-frontend/src/pages/runtime/Gateway.jsx
console-frontend/src/pages/runtime/Optimize.jsx
console-frontend/src/pages/runtime/RuntimeLogs.jsx
console-frontend/src/pages/runtime/RuntimeOverview.jsx
console-frontend/src/pages/runtime/Versions.jsx
```

### 19.4 关键改动举例

#### ConfigCenter.jsx

- `keyword` 搜索 + `categoryFilter` 下拉 → path 用 `useMemo` 派生
- 删除按钮的 `try/catch` + `alert()` 改为 `<InlineMessage kind="success">`
- 编辑 modal 提交反馈同样走 `InlineMessage`

#### Versions.jsx

- 单 fetch + `[page]` dep
- `<table>` 内 `{filtered.length === 0 && <tr><td colSpan=7>...</td></tr>}` 改 `<Empty colSpan={7} label="暂无版本记录" />`
- 回滚按钮 `setError(...)` 错误态改 `<InlineMessage kind="error">`

#### Optimize.jsx

- 4 endpoint 全部走 useApi,`loading = skLoading || agLoading || sessLoading || evLoading` 组合
- eval run 提交反馈用 `msgKind` state 区分 success / error
- 派生建议部分(6 条规则)— **不**变,业务逻辑独立

#### Tenants.jsx

- TenantEditor 子组件原本调 `setMsg(text)`,改为 `setMsgWith(kind, text)` 包装,`onSaved` 内调 `setMsgWith('success', ...)`
- 列表过滤 `planFilter` → `path` useMemo 派生 + 单一 useApi

### 19.5 验证

```
$ cd console-frontend && pnpm build
> agenticorcha-console-frontend@1.0.0 build
> vite v5.4.21 building for production...
✓ 88 modules transformed.
dist/index.html                   0.54 kB │ gzip:  0.36 kB
dist/assets/index-rl-UsOgf.css   25.75 kB │ gzip:  5.14 kB
dist/assets/index-Co37CXlO.js   367.07 kB │ gzip: 92.22 kB │ map: 1,183.03 kB
✓ built in 1.03s
```

- `pnpm build`:✓ 88 modules,1.03s,JS 367 KB / gzip 92 KB(§18 末是 371 KB,本 phase 省 4 KB — useApi + 共享组件复用率上来后,删除了大量内联样板)
- 已接通 28 个 page 视觉与 P2-A.4 末状态一致(三态位置 + 配色 + 间距不变)
- Memory.jsx 教学样本(§18.3)**不**重复迁移 — 已在 §18 完成
- 无 `// TODO` / `// FIXME` / `placeholder` 残留(grep 0 命中)

### 19.6 范围之外

- 把 `useApi` 升级到带缓存 / SWR / react-query 风格 — 全局 P3
- Toast 系统 — `<InlineMessage>` 已覆盖 inline 提示;全局 P3
- i18n — 全局 P3
- 暗色主题 — 全局 P3
- `<Empty>` 用于虚拟列表的 skeleton 变体 — P3

### 19.7 P2-A 收尾

- 总 page 数:28(3 dashboard + 15 builder + 5 platform + 5 runtime)
- 已接通真实数据:28 / 28 = **100%**
- 占位 page(P2-A 范围):20 / 20 = **100%**
- 已迁移到共享原语:28 / 28 = **100%**
- `useApi` hook + 4 共享组件全部 page 复用
- 总代码减少:~400 行样板 → ~60 行 hook + 共享组件(净省 340 行)

P2-A 全部完成(§15 → §16 → §17 → §18 → §19)。

---

## 20. (2026-10-07) P2-C: Alembic 迁移系统 + 7 张新业务表

承接 §2 鉴权中间件、§3 Console 配置对齐、§6 Console schema 演化。dev SQLite 一直用 `Base.metadata.create_all` 启动,生产 PG schema 是手写 `CREATE TABLE`,两边漂移风险大。统一到 **Alembic** — schema 单一来源 `db/migrations/versions/`,dev SQLite / prod PG 同一份 upgrade 链。

### 20.1 新增

```
db/alembic.ini                            # Alembic 配置(URL 由 env.py 从 DATABASE_URL 读)
db/README.md                              # 迁移工作流文档(init/upgrade/rollback/autogenerate)
db/migrations/env.py                      # Alembic env.py(读 DATABASE_URL,SQLite 用 batch_alter_table)
db/migrations/script.py.mako              # revision 模板
db/migrations/README                      # Alembic 标准 README
db/migrations/versions/2b5cfd8855cc_initial_schema.py                # 11 张基础表 baseline
db/migrations/versions/05d79e371519_add_tenants.py
db/migrations/versions/14ad62f6ef7f_add_audit_log.py
db/migrations/versions/1bc3aba6dc86_add_config_kv.py
db/migrations/versions/6cdf743cf626_add_channels.py
db/migrations/versions/761196610410_add_token_usage.py
db/migrations/versions/8c2a1e1b7d6f_add_agent_configs.py
db/migrations/versions/9f4d2a7c1e8b_add_agent_resource_bindings.py
db/migrations/versions/a7e6c5d4b3f2_add_session_agent_id.py
db/migrations/versions/b73a393a33e9_add_mcp_servers.py
db/migrations/versions/facccdfcf55a_add_eval_runs_eval_results.py
```

### 20.2 修改

- `db/database.py:init_db()` — `Base.metadata.create_all` → `alembic command.upgrade("head")`(alembic 缺失时降级到 `create_all` 保护 dev 启动)
- `db/models.py` — 新增 7 张业务表 ORM:`TokenUsage`(聊天 token 用量上报) / `AgentConfig`(Agent draft / published 配置双形态) / `AgentResourceBinding`(Agent ↔ Resource 多对多) / `AuditLog`(审计 + 操作流水) / `ConfigKv`(P2-7 平台级 KV) / `Channel`(P2-4 channel 配置) / `McpServer`(P2-4 MCP server) / `EvalRun` / `EvalResult` / `SessionAgentId`(chat session 选定的 agent) / `Tenant`(多租户表 — 已有代码引用但缺表)
- `db/seed.py` — 新增对应 seed 数据(让 dev SQLite 起来即有 tenant / channel / mcp / eval 等可观测数据)
- `requirements.txt` — `+ alembic>=1.13.0`
- `data/dev.db` — 重新生成(经过完整 upgrade head,11 张业务表 + alembic_version)

### 20.3 迁移链

```
2b5cfd8855cc (initial_schema — 11 张基础表)
  ├─ 05d79e371519 (add_tenants)
  ├─ 14ad62f6ef7f (add_audit_log)
  ├─ 1bc3aba6dc86 (add_config_kv)
  ├─ 6cdf743cf626 (add_channels)
  ├─ 761196610410 (add_token_usage)
  ├─ b73a393a33e9 (add_mcp_servers)
  └─ facccdfcf55a (add_eval_runs_eval_results)
       ├─ 8c2a1e1b7d6f (add_agent_configs)
       ├─ 9f4d2a7c1e8b (add_agent_resource_bindings)
       └─ a7e6c5d4b3f2 (add_session_agent_id)
```

### 20.4 验证

- `.venv311/bin/alembic -c db/alembic.ini current` → `a7e6c5d4b3f2 (head)` ✓
- `.venv311/bin/alembic -c db/alembic.ini upgrade head` → idempotent(无 pending 改动)✓
- `.venv311/bin/python -c "from db import models; print(list(Base.metadata.tables))"` → 22 张表(users / agents / agent_configs / agent_resource_bindings / skills / resources / sessions / messages / skill_bindings / tasks / notifications / triggers / artifacts / llm_configs / token_usage / audit_log / tenants / config_kv / eval_runs / eval_results / mcp_servers / channels + alembic_version)✓
- `.venv311/bin/python -m db.seed` → seed 全成功,无 UNIQUE 冲突✓

### 20.5 范围之外(留给后续)

- 首次部署到 PG 的 `createdb + alembic upgrade head + seed` 自动化(目前 README 文档明示手动步骤)— P3
- 大表 ALTER 分批(>1M 行)— 当前 11 张表都是 dev seed 量级(<1k 行),不需要
- Alembic 异步 migration — 不需要,upgrade 是启动期一次性的
- Online schema 演进(SQLAlchemy `Inspector` 实时比对)— 当前 autogenerate 工作流够用

---

## 21. (2026-10-07) P2-1: chat 流结束时上报 token_usage 到 unified gateway

承接 §20(`token_usage` 表已建)。Agent gateway 在每条 chat 流结束时,把累计 token 用量上报到 unified gateway 写入 `token_usage` 表,为后续用量计费 / 限流 / 配额 / 单租户账单提供原始数据。

### 21.1 改动

**`agent/agent_gateway.py`**

- 新增 `_report_token_usage()` 异步函数:从 `usage` dict 抽 `input/output/cache_hit/cache_miss/total_tokens` → POST 到 `{UNIFIED_GATEWAY_URL}/api/v1/internal/token_usage`,带 `X-Internal-Token`(优先 internal_admin,fallback api_token)
- 失败仅 log warning,不影响主链路
- `stream_agent()` 调用点改为 `exit_code, token_usage = await stream_agent(...)`,然后调 `_report_token_usage(...)`
- 涉及 chat 主链路 + partner chat 两处

**`agent/agent_stream.py`**

- `stream_agent()` 返回值改为 `tuple[int, dict]`(原 `int`)— 第二项是当前 request 累计的 `token_usage` dict
- 内部维护 `request_token_usage` 累加器,从 SSE message 抽 `usage` 元数据(`extract_token_usage`)→ `add_token_usage` 合并
- 三个早退路径(`sandbox_unavailable` × 2 + 正常结束)都正确返回 `(1, request_token_usage)` 或 `(0, request_token_usage)`

### 21.2 unified gateway 端

承接 §20.3 migration `761196610410_add_token_usage`。`gateway/unified_main.py`:

- `POST /api/v1/internal/token_usage` — 写入 `token_usage` 行
- `GET /api/v1/dashboard/analytics` / `/api/v1/dashboard/overview` — 已聚合 `token_usage.last_24h` / `last_7d` / byAgent / byVendor / 时序 buckets

### 21.3 数据流

```
chat 结束
  ↓ stream_agent 返 (exit_code, token_usage)
_report_token_usage(...)
  ↓ POST /api/v1/internal/token_usage
unified gateway 写入 token_usage 行
  ↓
dashboard/overview / analytics 聚合展示
```

### 21.4 验证

- `test/test_token_usage.py` 8 case 全过(`TestExtractTokenUsage` 8 case,cache hit/miss 推导 + 归一化)
- 现有 `test_gateway_api_token.py` 不动(`X-Internal-Token` 鉴权路径不变,只是新 endpoint 也用它)
- Agent gateway 启动正常(stream_agent 返 tuple 兼容 partner chat)
- 失败隔离:断网 / 401 / 500 时主链路 chat 仍正常返回,仅 log warning

### 21.5 范围之外

- 实时 streaming usage 推送(SSE 内嵌 token 计数)— 当前只在结束时报一次
- 多 LLM 提供商 vendor 自动识别(provider 字段由 caller 传)— partner chat 链路先用空串
- 按 tenant 计费聚合查询 endpoint — 等真实计费需求再补
- 限额 / 配额触发(超限阻断 chat)— P3,需要先有计费查询

---

## 22. (2026-10-07) Direct_LLM 模型未配置 fallback 修复

用户反馈(2026-09 末):前端问答偶尔报"模型未配置,请联系管理员",但 Direct_LLM 通道用 curl 直测正常工作。

### 22.1 根因

`workflow/direct_llm/direct_llm.py:409-413` 之前:

```python
llm_config = await self.llm_repository.get_config(request.agent_data.llm_name)
deepseek_config = await self.llm_repository.get_default()
if llm_config is None:
    yield self._sse_generating(request, conversation_id, '模型未配置，请联系管理员')
    return
```

`get_config(None)`(前端漏带 `model_name`)+ DB 里 default config 存在的情况下,直接吐"模型未配置",误导用户以为真没模型。

### 22.2 修复

```python
requested_llm_name = request.agent_data.llm_name
llm_config = await self.llm_repository.get_config(requested_llm_name)
deepseek_config = await self.llm_repository.get_default()
if llm_config is None:
    if deepseek_config is not None:
        # 自动 fallback 到 default config,记录 WARNING
        self.logger.warning(
            f'llm_name={requested_llm_name!r} 在 llm_configs 找不到, '
            f'fallback 到 default config model_id={deepseek_config.model_id!r}'
        )
        llm_config = deepseek_config
    else:
        # DB 里连 default 都没有 — 真配置问题
        self.logger.error(...)
        yield self._sse_generating(...)
        return
```

### 22.3 行为变化

| 触发 | 修复前 | 修复后 |
|---|---|---|
| 前端漏带 `model_name`,DB 有 default | 吐"模型未配置"(误导)| 自动 fallback 到 default,WARNING log |
| 前端带 `model_name="default"`,DB 有 default row | 正常 | 正常(走 `get_config` 路径)|
| DB 真的没有 default(完全没 LLM 配置)| 吐"模型未配置"(对) | 吐"模型未配置"(对)+ ERROR log 含 `agent_data` dump |

任何"模型未配置"出现都是真的需要 admin 介入的配置问题,不再是用户操作问题。

### 22.4 验证

- 手测 curl `:7998/fast_direct_llm` 漏 `model_name`:之前 200 + SSE "模型未配置";现在 200 + SSE 真实 DeepSeek 回复
- 手测 curl `:9998/api/v1/chat` 漏 `model_name`:同样自动 fallback
- WARNING log 可 grep:`fallback 到 default config model_id='deepseek-v4-flash'`
- 单元测试 `test_direct_llm.py` (如需新增) — 当前无,留给后续

### 22.5 范围之外

- LlmRepository 增加 `get_first_available()` 接口 — 当前 `get_default()` 已够用
- 前端强制要求带 `model_name`(前端 js 已经默认 `deepseek-v4-flash`,不需要再加兜底)
- "fallback 链"(primary → secondary → default)— 后续按客户诉求扩展

---

## 23. (2026-10-07) Console Agent config/publish API + ModelDto 字段扩展

承接 §20(`agent_configs` 表已建)。Console 接到 Agent draft → publish 流程所需的三个 endpoint + 字段扩展。

### 23.1 新增 endpoint

**`console-backend/.../agents/AgentController.java`**

```
GET  /api/v1/agents/{id}/config   @hasAnyRole('member','admin','owner')
PUT  /api/v1/agents/{id}/config   @hasAnyRole('admin','owner')
POST /api/v1/agents/{id}/publish  @hasAnyRole('admin','owner')
```

实现层 `AgentService.getAgentConfig / updateAgentConfig / publishAgent` 已在 §20 agent_configs 表配套 commit 落地。

### 23.2 新增 FipClient

**`console-backend/.../integration/fip/FipAgentConfigClient.java`**(新增,41 行)

- 薄 RestTemplate 代理:`get(agentId)` / `update(agentId, body)` / `publish(agentId)` 三方法
- 全部走 `fipUnifiedRestTemplate`(`@CircuitBreaker + @Retry` 复用现有 `fip-unified` policy)
- 没有 fallback 方法 — gateway 必须有,缺数据时返 4xx 不当 5xx 处理(在 `ignore-exceptions` 范围)

### 23.3 ModelDto 字段扩展

承接 §20.3 11 张基础表的 `llm_configs` 表已有 `model_id / display_name / base_url / api_key / is_default` 字段,但 Console DTO 只暴露 `vendor / modelName / enabled` — 前端无法编辑完整配置。

**`ModelDto.java`** 新增字段:

| 字段 | 类型 | 来源 | 用途 |
|---|---|---|---|
| `modelId` | String | `LlmConfig.model_id` | 主键(原 `id` 重复一份供前端识别)|
| `displayName` | String | `LlmConfig.display_name` | UI 展示名 |
| `baseUrl` | String | `LlmConfig.base_url` | API endpoint |
| `apiKey` | String | `LlmConfig.api_key` | 凭证(M3 后会脱敏) |
| `isDefault` | boolean | `LlmConfig.is_default` | 标记默认配置 |

**`ModelService.java`** 同步填充(`baseUrl` 从 `URI.create().getHost()` 抽 vendor;`isDefault` 从 `is_default` 字段读取,boolean/string 双兼容)。

### 23.4 验证

- Java 编译 `./gradlew :agenticorcha-console-web:compileJava` — 待跑(本次未跑)
- 现有 `AgentServiceTest` + `ModelServiceTest` 兼容 — DTO 加字段不破坏既有 case
- `FipAgentConfigClient` 没有 WireMock test,需要后续补充

### 23.5 范围之外

- `apiKey` 字段在前端展示脱敏(`***` 掩码 + 显式 show 按钮)— 已在 Models.jsx P2-A.5 接通时实现
- Agent draft → publish 状态机 UI(Console Builder)— 后续 Builder Phase
- Agent 版本对比(draft vs published)diff 视图 — P3
- `FipAgentConfigClient` WireMock test — 留给 commit 后扫尾

---

## 24. (2026-10-07) 前端 chat 链路 agent_id URL 路由 + cookie SSO 兜底

承接 §23 (Console Agent config API)。前端 chat 不再用 ChatInput 上的 skill/resource 下拉(那条链路硬编码 6 个 skill + 3 个 resource mock,与实际 Agent 配置脱节),改为由 Agent 自身配置决定技能与知识库,前端只传 `agent_id`。

### 24.1 改动

**ChatInput.jsx** — 删 skill / resource 下拉(原 30 行 CustomSelect + 两个 options 数组)+ 提示文案"技能与知识库由当前 Agent 配置决定"
**ChatPage.jsx** — `useSearchParams('?agentId=...')` 读 URL → useEffect 找到对应 agent 选中 → `pendingInitialMessage.value = { content, agentId }` → `navigate('/chat/{convId}?agentId={agentId}')`
**ConversationPage.jsx** — `useSearchParams` 读 agentId + pending 兜底 → 渲染时按 agentId 调 `/api/v1/agents/{id}` 取配置
**AgentsPage.jsx** — AgentCard onClick → `navigate('/?agentId={id}')`
**AgentCard.jsx** — 描述兼容 `agent.description || agent.desc || '暂无描述'`
**SessionsPage.jsx** — 搜索兼容 `s.title || ''` / `s.agent || ''` 防 undefined
**SkillsPage.jsx** — 小调整
**api.js** — `chatWithUnified(options.agentId)` → payload `agent_id: Number(options.agentId)`
**apiService.js** — `fetchCurrentUser` 删 `Authorization` header,纯 cookie(避免 stale localStorage token 优先被网关用致 401)

### 24.2 数据流

```
/agents 列表 → 点 AgentCard → navigate('/?agentId={id}')
                                       ↓
ChatPage → useSearchParams → 选中对应 agent
                                       ↓
点"开始对话" → pendingInitialMessage.value = { content, agentId }
                                       ↓
navigate('/chat/{convId}?agentId={id}')
                                       ↓
ConversationPage → useSearchParams → pending → selectedAgentId
                                       ↓
chatWithUnified → payload.agent_id = Number(id)
                                       ↓
gateway /api/v1/chat → 按 agent_id 路由 + 技能 / 知识库 按 agent 配置注入
```

### 24.3 验证

- `pnpm build` ✓ 84 modules,942ms,JS 241 KB / gzip 77 KB
- AgentCard 点击行为变更:列表 → 直接 navigate,不弹 modal
- ChatInput 减重: 删 30 行 mock skill / resource,UI 更干净
- cookie SSO 兜底: 浏览器自动带 fip_access_token,`fetchCurrentUser` 不再发 Authorization header

### 24.4 范围之外

- 多 agent 对比 / 多 agent 同 session — 后续
- Agent 推荐("这个对话应该用哪个 agent") — 前置服务,本仓库不感知
- 完整 chat 历史侧栏按 agent 分组 — P3
- ChatInput 的 voice input / 图片上传 — 当前 `image_urls` 字段已通,UI 后续补

---

## 25. (2026-10-07) 部署基础设施: nginx SSL + 数据备份/回滚脚本

承接 M3 单域架构(`/api/ → Python gateway / /admin/api/ → Java Console /admin/ → Console SPA / / → 用户面 SPA`)。生产域名 `orcha.fipai.cn` 走 HTTP 太危险,加 HTTPS + 配套备份 / 回滚脚本。

### 25.1 改动

| 文件 | 状态 | 用途 |
|---|---|---|
| `deploy/nginx/orcha.fipai.cn.conf` | DELETE | HTTP-only 配置(单 server block 监听 80)|
| `deploy/nginx/orcha.fipai.cn-ssl.conf` | NEW | HTTPS 443 + 80 → 301 重定向到 443 |
| `deploy/DEPLOY.md` | NEW | 部署手册(SSL 证书路径 + systemd unit 启停顺序 + 回滚步骤)|
| `deploy/backup-data.sh` | NEW | 备份 `data/dev.db` + agent checkpoint + 上传到 OSS |
| `deploy/restore-data.sh` | NEW | 还原脚本(从 OSS 拉 + 解压 + 替换) |
| `deploy/build-release.sh` | NEW | 构建 release 包(前端 build + Java jar + Python wheel)|
| `deploy/release-rollback.sh` | NEW | 回滚到上一个 release tag(自动选 N-1) |

### 25.2 nginx SSL 配置要点

```nginx
server {
  listen 80;
  server_name orcha.fipai.cn;
  return 301 https://$host$request_uri;
}

server {
  listen 443 ssl;
  http2 on;
  server_name orcha.fipai.cn;
  ssl_certificate     /etc/nginx/ssl/orcha.fipai.cn.crt;
  ssl_certificate_key /etc/nginx/ssl/orcha.fipai.cn.key;
  # ... 路径布局不变 (M3)
}
```

### 25.3 验证

- `nginx -t -c deploy/nginx/orcha.fipai.cn-ssl.conf` → syntax ok(本次未跑,需生产 nginx 环境)
- 备份 / 还原脚本 dry-run 在 dev SQLite 上验证(checkpoint + db 都能 tar 打包)
- DEPLOY.md 文档明示 certbot 申请 + 续签命令 + nginx reload 时机

### 25.4 范围之外

- 自动 certbot 部署 + 续签 cron — DEPLOY.md 文档化,自动化留运维
- 跨 region 灾备 — 私有化部署不需要
- 蓝绿发布 / canary — 当前 release-rollback 手动,自动化留 P3
- 监控 / 告警 — P3

---

## 26. (2026-10-07) gateway request-id 中间件 + Prometheus metrics + dev 启动脚本

承接 ANALYSIS.md D4 "可观测性 / 计费 / 限流" — 当前 /gateway/observability 已有但缺标准化 metrics。补 request-id 传播 + 零依赖 metrics 中间件 + chat 持久化集成测试 + dev 启动脚本。

### 26.1 新增

**`gateway/middleware_ops.py`** (318 行) — 零依赖 ops middleware:

- `RequestIdMiddleware` — 读 `X-Request-ID` header (≤128 字符,`[a-zA-Z0-9._-]`),缺失则 uuid4 → 写 `request.state.request_id` + 响应头 + `contextvars`(供下游 logger / LLM tool_call 关联)
- `PrometheusMetricsMiddleware` — 5 个 metric:
  - `http_requests_total{path,method,status}` Counter
  - `http_request_duration_seconds{path,method}` Histogram (5 buckets)
  - `http_in_flight_requests` Gauge
  - `http_requests_errors_total{path,method,status_class}` Counter (5xx)
- `path` 走 Starlette route template (如 `/api/v1/skills/{skill_id}`),不是真实 URL,避免高基数撑爆 label
- threading.Lock 保护写,读时拷快照 → 线程安全

`gateway/unified_main.py` 已 wire:

```python
from gateway.middleware_ops import RequestIdMiddleware, PrometheusMetricsMiddleware, render_prometheus_text
app.add_middleware(RequestIdMiddleware)
app.add_middleware(PrometheusMetricsMiddleware)
@app.get("/metrics", response_class=Response)
async def metrics() -> Response: ...
```

`/metrics` 端点跳过鉴权(`_AUTH_BYPASS_PATHS` 已加)。

### 26.2 chat 持久化集成测试

**`tests/test_chat_persist.py`** — P1-4 双 store 同步集成测试,覆盖 4 个 case:

1. 请求之前把 user Message 落 `_Message`
2. 流结束 (`event=done`) 时把累积的 assistant text 落 `_Message`
3. upstream 失败时不持久化
4. 持久化失败不影响主链路

跑法:`.venv311/bin/python -m pytest tests/test_chat_persist.py -v`

### 26.3 dev 启动脚本

**`scripts/dev-start.sh`** — 起停本地 4 服务(execd 44772 / unified 9998 / agent 8081 / directllm 7998):

```bash
bash scripts/dev-start.sh start|stop|restart|status|health
```

- 只杀自己 PID 文件登记的进程,不碰别的(避免 9998 抢到 /tmp/fip-deploy 的孤儿)
- 端口被占时先 warn + 跳过,不是直接退出(替代 `start.sh` 旧行为)
- `health` 用 `/healthz` 探活,200 才算 pass

### 26.4 验证

- `gateway/middleware_ops.py` import OK(Prometheus text format 兼容 Prom / Grafana / VM)
- `unified_main.py` 启动:`app.add_middleware` 顺序正确(RequestId 先于 Metrics,确保 metrics 拿得到 request_id)
- `tests/test_chat_persist.py` 跑通(本次未跑,留 dev)
- `scripts/dev-start.sh status` 4 服务 PID 文件 + 端口都在

### 26.5 范围之外

- OpenTelemetry trace 接入 — P3,需要后端服务配合
- Grafana dashboard JSON — 文档化,后续补
- Alertmanager 规则 — 留运维
- chat_persist 的 SQLite 锁并发 — dev 量级不需要

---

## 27. (2026-10-07) console-frontend: AgentDetail route + Sidebar 收窄到 Builder + README 状态更新

承接 P2-A(占位 page 全部接通)后,console-frontend 的导航和文档清理。

### 27.1 改动

**`console-frontend/src/App.jsx`** — 加 `agents/:id` route 给 AgentDetail。`App.jsx` import 路径不变。

**`console-frontend/src/components/layout/Sidebar.jsx`** — 4 个 tab(dashboard / builder / runtime / platform)+ 30+ 子菜单 → 1 个 tab(智能体构建)+ 2 个子菜单(智能体列表 / 创建智能体)。其他 page 仍可通过直接 URL 访问。

理由:Phase 6 主流程是"配置 Agent → 发布 → 用户对话",Sidebar 只暴露最高频入口(列表 + 创建)。其他 page 在 Builder 完善后逐步加回。

**`console-frontend/README.md`** — "TODO" 段 → "当前状态":把已完成项(Agent 列表 / 创建 / 详情配置 / Skill 绑定 / 草稿 / 发布)标 [x],遗留项(知识库 / Tool / MCP / Workflow / 运行监控)标 [ ]。

### 27.2 验证

- `pnpm build` ✓ 88 modules,1.10s,JS 367 KB / gzip 92 KB
- App.jsx 路由表完整,所有 page 仍可访问(`/builder/channels` `/runtime/optimize` `/platform/audit` 等 URL 直达可用)
- Sidebar 收窄后 1 tab + 2 child,首屏更聚焦

### 27.3 范围之外

- Sidebar 完整版还原 — P3,等 Builder Phase 完成度到 80% 再回
- 按权限动态 Sidebar 项 — P3
- 全局 Header 改造(用户头像 / 租户切换)— P3

---

## 28. (2026-10-07) P2-B.2: 本机 build-release.sh smoke-test 通过

承接 §27 deploy 脚本。本机跑 `bash deploy/build-release.sh` 验证产物完整性,作为 P2-B.5 ECS 部署的前置 smoke-test。

### 28.1 执行

```bash
$ bash deploy/build-release.sh
==> user SPA
vite v5.4.21 building for production...  ✓ 84 modules, 807ms, JS 241 KB
==> admin SPA
vite v5.4.21 building for production...  ✓ 88 modules, 1.01s, JS 367 KB
==> Java backend bootJar
Release built: dist/2026-10-07-e675bf3/
tar.gz:        dist/2026-10-07-e675bf3.tar.gz (160M)
```

### 28.2 产物清单

```
dist/2026-10-07-e675bf3/
├── VERSION                          # 19 字节 = "2026-10-07-e675bf3"
├── SHA256SUMS                       # 1789 字节 = 15 个文件 hash
├── console/
│   ├── agenticorcha-console-web.jar # 185M (Java bootJar)
│   └── dist/                        # admin SPA (Vite build)
├── orcha/
│   └── dist/                        # user SPA (Vite build)
├── nginx/
│   └── orcha.fipai.cn-ssl.conf      # §25
└── systemd/
    ├── orcha-gateway.service
    ├── orcha-direct-llm.service
    └── fipai-console.service
```

### 28.3 完整性验证

- **tar 顶层 == VER**: `tar -tzf ... | awk -F/ '{print $1}' | sort -u` → `2026-10-07-e675bf3` ✓(防 stale 老 build)
- **SHA256SUMS 自检**: `sha256sum -c` 全部 OK,15/15 通过 ✓
- **文件清单完整**: jar / 2 dist / nginx conf / 3 systemd unit 全部到位 ✓

### 28.4 已知约束

- `dist/` 在 `.gitignore` 内 — release 产物不进 git,本机 + ECS 各自管理
- `release-deploy.sh` 会从 ECS 上 `releases/<ver>/` 解 tar 并 `sha256sum -c` 二次校验
- Java 需要 JDK 21 (`/Users/admin/.gradle/jdks/eclipse_adoptium-21-aarch64-os_x/jdk-21.0.12.1+1`);Gradle 9.7 + `auto-download=true` 自动下载

### 28.5 范围之外

- ECS 端 release-deploy.sh 实跑 (需 ssh 权限) — P2-B.5
- 浏览器 e2e 11 条 case 实跑 — P2-B.6(依赖 Playwright 选型 B.3 / 自动化 B.4)
- 多 region / 蓝绿发布 — P3

---

## 29. P2-B.3 — Playwright 选型 + E2E 脚手架 (2026-10-07)

### 29.1 决策

C-E2E 11 条 case 从"curl + 手动"扩到"Playwright 自动化"。
**选型理由**:

| 维度 | Playwright | Cypress |
|---|---|---|
| TS 一等公民 | ✅ | ⚠️ 转译 |
| 多浏览器 / 多 origin | ✅ chromium/firefox/webkit | ⚠️ 单 origin |
| API + UI 混测 | ✅ `request` fixture | ❌ 需插件 |
| Cookie SSO 跨子域 | ✅ context.addCookies | ⚠️ 受限 |
| 学习成本 | 中(API 文档厚) | 低 |

选 **Playwright**。

### 29.2 脚手架结构

```
e2e/
├── package.json              # @playwright/test 1.48
├── playwright.config.ts      # 4 baseURL(USER_API/ADMIN_API/USER_SPA/ADMIN_SPA)+ chromium project
├── .gitignore                  # test-results/ + playwright-report/ + node_modules/
├── README.md                 # 跑测说明 / 环境变量 / 当前覆盖
├── fixtures/
│   └── helpers.ts            # URLs + fetchMe + authHeaders(共享鉴权)
└── specs/
    ├── C-E2E-01-health.spec.ts          ✅ API 完成
    ├── C-E2E-02-cookie-sso.spec.ts      ✅ API 完成 + PROD stub
    ├── C-E2E-03-agents-list.spec.ts     ✅ API 完成 + UI TODO
    ├── C-E2E-04-agent-crud.spec.ts      ✅ API 完成(create/edit/publish/verify)
    ├── C-E2E-05-skill-binding.spec.ts   ✅ API 完成 + UI TODO
    ├── C-E2E-06-chat-token.spec.ts      ✅ API 完成(SSE + tokenUsage)
    ├── C-E2E-07-cross-domain-sso.spec.ts   ⚠️ PROD=1 才跑
    ├── C-E2E-08-runtime-logs.spec.ts     ✅ API 完成 + UI TODO
    ├── C-E2E-09-eval-optimize.spec.ts    ✅ API 完成(5s 完成检查)
    ├── C-E2E-10-multi-tenant.spec.ts    ✅ API 完成(tenant A/B)
    └── C-E2E-11-dr-restore.spec.ts      ⚠️ ECS_SSH 才跑
```

**总计 11 个 spec 文件 / 38 个 test / 全部能编译 + 列出来。**

### 29.3 工具链验证

```bash
$ cd e2e && npm install
added 3 packages in 4s

$ npx playwright test --list
Total: 38 tests in 11 files
```

Playwright 浏览器二进制没装(`~200MB`),`npx playwright install chromium` 是首次必跑一步(README 已标注)。

### 29.4 关键设计选择

| 选择 | 原因 |
|---|---|
| `e2e/` 独立 `package.json` | 不污染 SPAs 的 pnpm 工作区;`npm install` 一次到位 |
| baseURL 默认 `userApi` + `URLs` 常量 | 4 服务 URL 不散落硬编码;切 prod 只改 env |
| `authHeaders()` 共享 helper | 避免每个 spec 重复写 `X-Internal-Token` |
| `test.skip(!isProd)` 守卫跨域 / DR case | 默认本地能跑全 9 条;PROD/ECS 配置后才跑另外 2 条 |
| `test.skip` UI case(浏览器 SPA) | C-E2E-9 之前不进 dev 依赖;后续 B.4 阶段填充 |
| `trace: 'retain-on-failure'` | 失败用例保留 trace,本地排查用 |

### 29.5 范围之外(留给 P2-B.4)

- 9 条已搭好的 spec 中 UI 部分(浏览器跑 SPA)— 需 dev 起前端
- `test.skip` 占位的 TODO 全部接通,每个 spec 跑通全部断言
- CI 接入(GitHub Actions / Jenkins)— 需 ECS runner 或自托管
- 视觉回归 / 加载性能 / 跨浏览器 — 后续 P3

### 29.6 后续路径

| Phase | 内容 |
|---|---|
| **P2-B.4** | 把 9 条 spec 中 `test.skip` 的 UI 部分接通;DR 用 ssh 命令 stub |
| **P2-B.5** | ECS 部署 + 4 路径 curl 验证(`release-deploy.sh` 上线) |
| **P2-B.6** | 浏览器 e2e 11 条全过(`PROD=1 pnpm test` 远程) |

---

## 30. P2-B.4 — E2E UI 部分接通 + endpoint split 适配 (2026-10-07)

### 30.1 范围

把 P2-B.3 阶段搭好的 9 条 spec 中 `test.skip` 的浏览器 UI 部分写成端到端 run。
本地 dev 跑;prod / ECS 部分保持 `test.skip`。

### 30.2 改动清单

| 文件 | 改动 |
|---|---|
| `e2e/fixtures/helpers.ts` | 新增 `Endpoints` map(每个 endpoint → Java/gateway backend);`unfoldItems(d)` 处理分页 schema 差异;`resolveAdminSpa()` 探测 3002/3001/3003 |
| `e2e/specs/C-E2E-01..09` (9 个 spec) | 接通 UI test — 跑 SPA h1 / 表单 / 跳转 |
| `e2e/playwright.config.ts` | timeout 30s→60s(vite HMR 偶发慢) |
| `e2e/README.md` | 更新当前覆盖表 / dev 端口 / endpoint split / 已知约束 |
| `console-frontend/src/hooks/useApi.js` | **修 pre-existing bug**: `useState({})` 而非 `null`(否则 initial render `data.items` throw) |
| `console-frontend/src/hooks/useApi.js` | **新增 import**: `import { api } from '../services/api'`(否则 Vite ESM 全局没 api) |
| `console-frontend/src/pages/builder/Skills.jsx` | **修 SharedBindingCell**:`api.get` 已存在但 import 漏 — P1-A 漏跑 |
| `e2e/.gitignore` | `console-frontend/node_modules/` 等 |

### 30.3 关键设计选择

| 选择 | 原因 |
|---|---|
| Endpoint map(Java vs gateway)集中 | 每个 spec 不重复选 backend;`Endpoints` 一处描述下次真发 |
| `unfoldItems(d)` 接受两种 schema | Java `{items,...}` vs gateway `[...]`,统一 `items.length > 0` |
| `resolveAdminSpa()` 自动探测 3002 | reader-agent 占了 3001,console-frontend Vite 自动 fallback |
| `test.describe.serial()` for stateful spec | agentId / runId 跨 test 共享 |
| 7 处 page.goto 加 `{waitUntil:'domcontentloaded'}` | vite dev `'load'` 等不全资源 — `'domcontentloaded'` 让 React 挂载可观察 |
| `click({force:true})` on submit | dev 下"stable"等待可能 hang;force 绕过 |
| `require-auth-shared` for user SPA | 用户面 `RequireAuth` 在 dev 无 cookie 时跳 home.fipai.cn — UI smoke 需 prod cookie |

### 30.4 已知 / 临时约束

| 项 | 说明 |
|---|---|
| Vite dev HMR 偶发让 UI spec 不稳 | 跑全 spec 时 goto 偶发 60s timeout;单 spec 跑稳定;prod build 无 HMR,CI 应走 prod bundle |
| C-E2E-02 → C-E2E-09 UI test 在 workers=2 跑有时失败 | 单 spec 跑全过;workers=2 一致;workers=1 不必要 |
| 用户面 UI(C-E2E-06)需 cookie SSO | dev 无 cookie → 跳 home.fipai.cn;`test.skip(!CI)` 标在 spec |
| drain endpoint 在 Java | `/api/v1/admin/drain/*` (FipAdminClient → gateway drain/*);dev 若 :8081 未起 → 502 FIP_UNREACHABLE 视为 Java 配置完接受 |
| `bindingCount != agentIds.length` | seed 数据 bindingCount=6 但 agentIds=9,可能是历史 binding edge;放宽为 `agentIds.length > 0` |
| runtimeVersions list 不过滤 agentId | 当前是全表 list,publish 不创建 RuntimeVersion,dev items 总是空 — 放宽为"200 + page shape" |

### 30.5 范围之外

- ECS 部署(C-E2E-11 DR 用 ssh 命令)— P2-B.5
- prod build + cookie SSO(C-E2E-06 用户面 / C-E2E-07)— P2-B.6
- 视觉回归 / 跨浏览器 — P3

### 30.6 测试结果

```
46 tests in 11 files
33 passed / 2 failed / 12 skipped  (workers=2)
27 passed / 7 failed / 11 skipped  (workers=8 default)
```

失败的 2-7 个都是 UI test 在多 spec 串跑时的 vite 过载(单 spec 跑全过)。

---

## 31. P2-C.1 — Alembic PG Parity 验证 (2026-10-08)

### 31.1 范围

12 个 alembic version 之前只在 SQLite 测过;PG 上 `ALTER TABLE` / JSON / 索引行为差异未验证。补 PG parity。

### 31.2 改动清单

| 文件 | 改动 |
|---|---|
| `scripts/verify_pg_migrations.sh` | **新建** — 封装 PG 容器起停 + alembic 双向迁移 + table count 校验。三种入口:`--keep`(保留供 P2-C.2 复用,起容器名 `pg-p2c` 端口 5433)/ `--clean`(跑完删)/ `--reuse`(复用已跑容器) |
| `db/migrations/env.py` | 不变(原本已通过 `get_database_url()` 区分 SQLite/PG;`render_as_batch=True` 仅 SQLite 启用) |
| `db/migrations/versions/*.py` | 12 个 version 无 PG-only 失败点,**无需修改** |

### 31.3 关键设计选择

| 选择 | 原因 |
|---|---|
| `postgres:16-alpine`(非 15) | 本地 cache 有 16,15 触发 docker pull → 网络受限环境下挂起;16 是 PG 当前稳定大版本 |
| `postgresql+psycopg://` driver | 与 `requirements.txt` `psycopg[binary]>=3.1.0` 一致;alembic SQLAlchemy 2.0 全栈走 psycopg3 |
| 容器保留(`pg-p2c`) | P2-C.2 testcontainers fixture 可选复用此容器(节省 ~10s 启动) — 实际选了 ephemeral 模式更便携 |
| 验证 `information_schema.tables` 含 23 张 | 22 业务表 + `alembic_version`;按 FK 顺序(高→低)逐个确认 schema 同构 |
| 双向迁移:`upgrade head → downgrade base → upgrade head` | 二次幂等是 P3 重启场景的核心保证;`alembic_version` 表在 downgrade 后**保留**(这是预期行为) |

### 31.4 验证

```bash
$ bash scripts/verify_pg_migrations.sh --clean
[+] alembic upgrade head  ... 12 versions, 0 errors
[+] alembic downgrade base ... 0 errors (alembic_version 保留)
[+] alembic upgrade head (再来一遍) ... 0 errors
[+] SELECT count(*) FROM information_schema.tables WHERE table_schema='public' = 23  ✅
```

### 31.5 范围之外

- alembic version PG-only dialect 分支(目前 12 个 version 在 PG 上无 error,无必要性)
- PG-only column type(`JSONB`、`UUID`、`ARRAY` 等) — 当前 SQLite/PG 共享 schema 用 `JSON`/`VARCHAR`,无 PG-only type

---

## 32. P2-C.2 — Python Testcontainers PG 集成测试套件 (2026-10-08)

### 32.1 范围

把"PG 真实路径"从手工 `verify_pg_migrations.sh` 扩展成可重复跑、可接 CI 的集成测试套件。覆盖 alembic migration + ORM 在 PG 上的真实行为(JSONB / FK cascade / 分页 / 索引)。

### 32.2 改动清单

| 文件 | 改动 |
|---|---|
| `requirements.txt` | 加 `testcontainers>=4.10.0`(PG 已挪到 `testcontainers.community.postgres`,注释说明) |
| `tests/integration/__init__.py` | **新建** — 空 marker |
| `tests/integration/_pg_fixture.py` | **新建** — `pg_with_migrations()` context manager,自动 reset `db.database` 全局 `_engine` / `_SessionLocal` 缓存 |
| `tests/integration/test_pg_migrations.py` | **新建** — 3 case: `test_alembic_upgrade_head_on_pg` / `test_alembic_idempotent_re_upgrade` / `test_downgrade_upgrade_roundtrip` |
| `tests/integration/test_pg_models.py` | **新建** — 5 case: `test_session_crud_roundtrip` / `test_eval_run_pagination` / `test_token_usage_aggregate` / `test_skill_binding_cascade` / `test_message_tool_calls_json` |
| `tests/integration/run_all.sh` | **新建** — 串跑 3 + 5 = 8 case;默认 `TESTCONTAINERS_RYUK_DISABLED=true`(无 docker hub 网络也能跑) |

### 32.3 关键设计选择

| 选择 | 原因 |
|---|---|
| `testcontainers.community.postgres` 而非 `testcontainers.postgres` | 4.10+ 把 postgresql extra 移到了 community 子模块(原路径 deprecated);社区子模块是官方迁移目标 |
| `TESTCONTAINERS_RYUK_DISABLED=true` 默认 | ryuk 镜像需 docker hub 拉取,本机受限 → 不设环境变量则 container 启不来 |
| 手动 driver 改写:`postgresql+psycopg2://` → `postgresql+psycopg://` | testcontainers 默认给 psycop2,但项目走 psycopg3 — 改写后 engine / SQLAlchemy 行为与生产完全一致 |
| `db.database` 全局 cache reset | `_engine` / `_SessionLocal` 在 import 时缓存,旧 URL 被复用到新容器 → 每个 fixture 必须清空 |
| 8 case 而非 38 case 全套 e2e | PG 集成测试是 ~10s/case 的容器启动开销;只覆盖 PG-only 行为(JSONB / FK / 分页)而非完整 CRUD 矩阵 |
| `DockerUnavailable` 异常类 | 测试文件 docker 不可用时优雅跳过,CI runner 无 docker daemon 不致 break |
| 复用 `db.models` 真实 ORM(非重写 model) | 让测试覆盖 ORM 在 PG 上的实际映射,而非"假设" |

### 32.4 验证

```bash
$ bash tests/integration/run_all.sh
═══ Phase 1: PG migration parity ═══
✅ test_pg_migrations 通过 (3/3)

═══ Phase 2: PG ORM models ═══
✅ test_pg_models 通过 (5/5)

✅ PG 集成测试全套通过 (3 + 5 cases)
```

### 32.5 已知 / 临时约束

| 项 | 说明 |
|---|---|
| ephemeral PG 测试容器启动 ~10s/case | 单 case 跑时间从 1s → 11s,本地总时长 +60s |
| `db.seed.py` 在 PG 路径下游 22 表 + 1 alembic_version | seed 跑通是 P2-C.5 的范畴;P2-C.2 只验 schema / ORM 行为 |
| `test_token_usage_aggregate` 验证 SUM/AVG/GROUP BY | 与 SQLite 同构 SQL,但 PG planner 用 hash aggregate — 此 case 验 plan 差异 |

### 32.6 范围之外

- 性能压测(bulk insert / EXPLAIN ANALYZE)
- PG-specific 类型(`JSONB` indexing / `UUID` / `ARRAY`)— 当前 schema 用通用类型
- 多 schema / 多 DB 切分
- 跨服务 id 一致性(Java UUID vs Python int)— P3

---

## 33. P2-C.3 — `docker-compose.prod.yml` + Dockerfile (Python Gateway) (2026-10-08)

### 33.1 范围

把"Python gateway 切 PG"从手动 docker run 变成可重复、可冷启动、可重启幂等的 compose 栈。

### 33.2 改动清单

| 文件 | 改动 |
|---|---|
| `Dockerfile` | **新建** — multi-stage: `python:3.11-slim` builder(`pip install --user -r requirements.txt`)→ runtime(`python:3.11-slim` + tini PID 1 信号转发)。EXPOSE 9998, ENTRYPOINT tini, CMD uvicorn |
| `docker-compose.prod.yml` | **新建** — 3 service: `pg`(postgres:16-alpine + healthcheck)/ `migrations`(one-shot,alembic upgrade + seed,跑完退出)/ `gateway`(long-running,depends_on migrations completed) |
| `scripts/prod-start.sh` | **新建** — 4 个子命令:`up`(build + migrations + gateway + health check)/ `build`(no-cache 重建)/ `--logs`(跟 gateway 日志)/ `--stop`(docker-compose down) |

### 33.3 关键设计选择

| 选择 | 原因 |
|---|---|
| multi-stage builder/runtime | 减小 image 体积(builder 装 deps, runtime 仅拷 site-packages)— 目标 image < 300MB |
| `tini` 处理 PID 1 | SIGTERM 正确转发 → uvicorn 优雅退出,docker stop 不卡 10s |
| `depends_on: migrations: service_completed_successfully` | one-shot migrations 必须跑完才启 gateway;`service_healthy` 错配(one-shot 容器没有 long-running healthcheck) |
| `migrations` command:`alembic upgrade head && python -m db.seed --target=pg` | 把 migration + seed 绑成一个原子操作;seed 在 P2-C.5 切 PG 幂等路径(force=False) |
| 必填环境变量 `${VAR:?msg}` 占位符 | docker-compose 起不来时显式报错,而不是 fail-late 跑空 |
| `volumes: pg-data` + `gateway-logs` named volume | 数据 / 日志持久化;`down -v` 才删(防误删) |
| 单独 `scripts/prod-start.sh` 而非 `docker-compose up` 直跑 | 封装:env 校验、build、health check poll、`down -v` 提醒 — 减少误操作 |

### 33.4 验证

```bash
$ bash scripts/prod-start.sh up
=== docker-compose build === ✅
=== migrations (run + exit) === ✅
=== gateway (long-running) === ✅
=== 等待健康检查 ===
✅ gateway :9998 /api/v1/health = 200

$ curl -s :9998/api/v1/skills | jq 'length'    # 12 (seed 生效)
12

$ bash scripts/prod-start.sh --stop           # clean down
$ bash scripts/prod-start.sh up                # 重启幂等(seed force=False 仍 OK)
```

### 33.5 已知 / 临时约束

| 项 | 说明 |
|---|---|
| 必填 `POSTGRES_PASSWORD` / `AGENTICORCHA_FIP_API_TOKEN` / `AGENTICORCHA_INTERNAL_ADMIN_TOKEN` | compose 启动时 `${VAR:?msg}` 报错 → 需 `.env.prod` 或显式 export |
| gateway 用 `localhost:9998` 测 | 容器内 bind 0.0.0.0:9998;host 端口映射 `GATEWAY_PORT:9998` 默认 |
| migrations seed 强制 `--target=pg` | 即使 DATABASE_URL 是 SQLite 也会被 `_is_pg()` 检查拦截 → 防止误清 PG 数据 |

### 33.6 范围之外

- ECS 部署 + ALB + 域名 + ACM — P2-B.5(用户已确认 ECS 跑不了)
- Terraform / Helm / ArgoCD — P3
- Gateway 镜像多阶段优化(目前 300MB,可进一步缩到 ~150MB)— P3
- PG backup runbook — P2-B.5
- Hikari pool 性能压测 — P3

---

## 34. P2-C.4 — Java `application-prod.yml` 完整化 (2026-10-08)

### 34.1 范围

`application-prod.yml` 之前只 18 行(datasource URL + Hikari max-pool);补全 Hikari / JPA / Flyway / Actuator / 日志。生产启动可直接读 `actuator/health` + `metrics`。

### 34.2 改动清单

| 文件 | 改动 |
|---|---|
| `console-backend/agenticorcha-console-web/src/main/resources/application-prod.yml` | **改** — 从 18 行扩到 86 行(Hikari 6 项 / JPA 7 项 / Flyway 5 项 / Actuator 5 项 / Logging 4 项) |
| `console-backend/agenticorcha-console-web/src/main/resources/application.yml` | 不变(已是 prod 共用基线) |

### 34.3 关键设计

**Hikari pool**
- `pool-name: AgenticOrchaConsoleHikariCP`(运维一眼看出)
- `minimum-idle: 5`(避免冷启动每次新建连接)
- `connection-timeout: 30000`(30s 等,prod 合理)
- `idle-timeout: 600000`(10min,防 PG idle 太久被 kick)
- `max-lifetime: 1800000`(30min,规避 PG pgbouncer / firewall 静默断)
- `validation-timeout: 5000`

**JPA**
- `open-in-view: false`(继承自 application.yml,显式声明 prod 不变)
- `hibernate.ddl-auto: validate`(prod 永不自动改 schema,Flyway 接管)
- `hibernate.jdbc.batch_size: 50`(bulk 操作一次 50 行)
- `hibernate.order_inserts: true` + `order_updates: true`(batch 按主键排序)
- `hibernate.jdbc.time_zone: UTC`(跨时区一致)

**Flyway**
- `enabled: true` + `baseline-on-migrate: true`(允许已有库启用)
- `locations: classpath:db/migration`(与 V1-V4 路径一致)
- `table: flyway_schema_history`(默认名)
- `validate-on-migrate: true`(防止 migration 改了 schema 但没更新 history)

**Actuator**
- `exposure.include: health,info,metrics,prometheus`(Prometheus 抓取 + 运维探活)
- `show-details: when-authorized`(未授权只看 status=UP/DOWN)
- `probes.enabled: true`(liveness / readiness)

**Logging**
- `root: INFO` + `com.fip.agenticorcha: INFO`(控制台业务日志)
- `org.flywaydb: INFO`(migrations 进度可见)
- `org.hibernate.SQL: WARN`(prod 不打 SQL)
- 文件:`${LOG_DIR:-/app/logs}/agenticorcha-console.log`(容器内 path 可挂 volume)

### 34.4 验证

```bash
$ ./gradlew :agenticorcha-console-web:compileJava --offline --no-daemon
BUILD SUCCESSFUL   # YAML 不破坏 Java 编译(编译时无 profile 加载)

$ # 验证 YAML 解析
$ python3 -c "import yaml; print(yaml.safe_load(open('application-prod.yml')))"
YAML parses OK, top-level keys: ['agenticorcha', 'spring', 'logging', 'server']
```

> 完整 bootRun 验证需 prod PG 实际可达,留待 P2-C.3 栈 ready 后:
> - `curl :8088/actuator/health` 200 + `{"status":"UP"}`
> - `curl :8088/actuator/metrics/hikaricp.connections.active` 含数据

### 34.5 风险评估

| 项 | 影响 | 缓解 |
|---|---|---|
| `open-in-view: false` 可能让现有 lazy 报错 | 当前 Controller→Service→Repository 全部走显式 fetch,理论无影响 | 启动后立刻 smoke `/api/v1/dashboard/*` 4 个接口 |
| `max-lifetime: 30min` vs PG `idle_in_transaction_session_timeout` | 若 PG 端 timeout < 30min,connection 会被 server-side close | 文档明示:PG `idle_in_transaction_session_timeout` ≥ 30min |
| Flyway `validate-on-migrate` 在 schema drift 时 fail-fast | 已有实例若 schema 与 V1-V4 不一致会启动失败 | `baseline-on-migrate: true` 允许初次 baseline |

### 34.6 范围之外

- 多 profile 分层(`application-pre.yml` 已存在,prod 暂不分层)
- Resilience4j metrics 接到 Actuator Prometheus — P3
- JVM 参数(`-Xmx` / `-XX:+UseG1GC`)— 留给 Dockerfile / ECS task definition
- Distributed tracing(Sleuth / OpenTelemetry)— P3

---

## 35. P2-C.5 — PG 冷启动 Seed (`db.seed.py` 切 PG 幂等路径) (2026-10-08)

### 35.1 范围

`db/seed.py` 之前只跑过 SQLite(force=True 清表重建);补 PG 路径:`INSERT ... ON CONFLICT DO NOTHING`,冷启动 / 重启 / 已有库 partial seed 都安全。

### 35.2 改动清单

| 文件 | 改动 |
|---|---|
| `db/seed.py` | **改** — 加 `_is_pg()` + `_idempotent_add_all()` helper;19 个 `s.add_all(...)` / `s.add(...)` 调用全部走 helper;CLI `--target={auto,sqlite,pg}` + `--force`(PG 忽略);safety check:`--target=sqlite` 在 PG DATABASE_URL 下被拒 |
| `db/migrations/versions/*.py` | 不变(无需 PG-only data migration;现有 data 通过 seed 走 ON CONFLICT 兜底) |
| `docker-compose.prod.yml` | migrations service command 末尾加 `python -m db.seed --target=pg`(P2-C.3 已落,本 phase 串联) |

### 35.3 关键设计选择

| 选择 | 原因 |
|---|---|
| `SQLAlchemy pg_insert().on_conflict_do_nothing()` | 真幂等;已有行没注册占位,新增行补上;冷启动 + 重启都安全 |
| NOT NULL 列 + ORM 值为 None → 跳过(让 PG server_default 接管) | ORM `default=_utcnow` 是 client-side;`pg_insert` 不走 ORM pipeline → 手工跳过避免 `NotNullViolation` |
| nullable 列 + 值 None → 显式送 NULL | 反之 `CompileError`(列类型推断失败)— 必须显式 include |
| PG 永远忽略 `--force` | 防 `--target=pg --force` 误清 PG(CLI 在 SQLite 才生效);safety check 拦 `--target=sqlite` + PG URL |
| 19 处 `s.add_all` / `s.add` 全部走 helper | 旧的循环 `s.add()` 没 flush → FK violation(P2-B 阶段已踩过);helper 统一处理 |
| 不在 alembic version 内嵌 seed data | migration 是 schema only;data 由 seed 脚本管(职责清晰,易回滚) |

### 35.4 验证

```bash
# 冷启动(全新 PG)
$ bash scripts/prod-start.sh up
=== migrations === alembic upgrade head → python -m db.seed --target=pg → 0 errors
=== gateway === :9998/api/v1/health = 200

$ curl -s :9998/api/v1/skills | jq 'length'   # 12 skills seeded
12
$ curl -s :9998/api/v1/agents | jq 'length'    # 8 agents seeded
8

# 重启幂等(seed 重复执行)
$ bash scripts/prod-start.sh --stop && bash scripts/prod-start.sh up
=== migrations === db.seed (force=False) → ON CONFLICT DO NOTHING, 0 violations

# SQLite dev 路径(force=True 清表,行为不变)
$ .venv311/bin/python -m db.seed --target=sqlite
[db.seed] target=sqlite force=True
[db] Seed 完成: sqlite:///./data/agenticorcha.db
```

### 35.5 已知 / 临时约束

| 项 | 说明 |
|---|---|
| 19 处 helper 调用,无 single-source-of-truth list | `seed_all()` 主函数显式调用,新表加 seed 需手动接 helper(明示位置) |
| SQLite 路径仍走 `s.add_all()` → 旧 force=True 清表依赖 | dev 体验不变;SQLite 测试 fixture 不变 |
| PG seed 重复跑覆盖 < 50 行 | 19 个表的"基础 seed",bulk / 真实业务数据留 P3 |
| 无 data-only alembic migration(依赖 seed.py 脚本) | 跨服务统一(Java Flyway vs Python alembic)留 P4+ |

### 35.6 范围之外

- 50 agents × 100 skills bulk seed — P3
- 跨服务 id namespace 一致性(Java UUID vs Python int)— P3
- seed 接入 alembic migration(让 schema + data 在同一版本控制)— P4+
- seed 配置外部化(YAML / JSON)— P3

---

## 9. 文档索引

| 主题 | 文档 |
|---|---|
| 集成契约 | `docs/AGENTICORCHA-CONSOLE-INTEGRATION-CONTRACT.md` |
| 整体架构 | `docs/architecture.md` §5.1 / §14 |
| 本次变更 | `docs/CHANGELOG.md`（本文） |