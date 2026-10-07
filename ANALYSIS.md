# AgenticOrcha — 前瞻性分析(2026-10-06)

> 目的:把仓库当前状态、债务、推荐优先级一次性盘点,作为后续接手 + 路线决策的依据。
>
> 与既有文档关系:本文不重复 [README.md](README.md)(产品定位)、[HANDOVER.md](docs/HANDOVER.md)(运维/职责边界)、
> [project-roadmap.md](docs/project-roadmap.md)(阶段划分)、[architecture-product.md](docs/architecture-product.md)(合并后架构)。
> 本文档补充"现在到底是什么样、能从哪里继续打磨"的判断。

---

## 1. 一句话现状

AgenticOrcha = **用户面对话 SPA** + **运营控制台 SPA** + **Python gateway** (Starlette, `:9998`)
+ **Java console-backend** (Spring Boot, `:8088`),通过 `orcha.fipai.cn` 单域 nginx + cookie SSO
整合。沙箱采用"单 execd + proot 多租户隔离"的 Phase 1 形态;Phase 0-2 已完成,Phase 3 (K8s per-user)
未启动,Phase 4 (静态扫描等) 仅留 TODO。

M1-M5(2026-09 合并期)全部 ✅;M6 部署 + 浏览器验收 ⏳;后续 backlog 见 §4。

---

## 2. 仓库结构与职责

```
02AgenticOrcha/                                ← 一树 = 一产品(2026-09 合并后)
├── gateway/                    ← Python Starlette 统一网关 :9998
│   └── unified_main.py         ★ 唯一对外入口;12 个 list 端点(裸数组 / 包装体双模式)+ 鉴权双层(JWT/dev)
├── agent/                      ← Agent 运行时
│   ├── agent_gateway.py        ★ /api/chat、/api/partner/chat、/files、drain
│   ├── agent_factory.py         ★  create_deep_agent + 按 model_id 缓存
│   ├── agent_stream.py           ★  流式跑图、注入 request scope、压缩、token 统计
│   ├── local_command_sandbox.py  ★  execd HTTP + proot 包装 + execute_managed
│   ├── session_checkpointer.py   ★  memory / sqlite / postgres 工厂
│   ├── filtered_skills_middleware.py  按 owned_skills 注入元数据
│   ├── system_prompt_middleware.py / tool_description_middleware.py / tool_time_footer_middleware.py
│   ├── skill_access.py / skill_selection.py / skill_paths.py / skill_catalog.py / skill_callback.py
│   ├── history_system_prompt.py / compact_todo_list.py / output_guard.py / guarded_filesystem.py
│   ├── session_history.py / partner_request.py / partner_sse.py / partner_sandbox.py / file_deploy.py
│   └── aicore_channel.py / model_config.py / user_registry.py / gateway_config.py / local_execd.py / local_model.py
├── workflow/                   ← DirectLLM 引擎 :7998 + LangGraph 节点(部分)
├── dify/                       ← dify 适配器(会话图)
├── nlp/  llm_tools/  digital_human/  shared/  entity/  config/  utils/  db/  api/  scripts/
├── system_skill/               ← 平台技能源码树(运行时挂载到 `/app/skills`)
├── frontend/                   ← 用户面 SPA (Vite + React)
├── console-backend/            ← 运营控制台 Java 后端 :8088(包名 `com.fip.agenticorcha.console`)
│   └── agenticorcha-console-web/src/main/java/com/fip/agenticorcha/console/
│       ├── api/                ← Fip*Client HTTP 调用 + Service/Dto
│       ├── web/  controller/
│       └── integration/  common/  config/
├── console-frontend/           ← 控制台 SPA (Vite + React, 27 占位 page 已 React 化)
├── deploy/
│   ├── nginx/{orcha,console}.fipai.cn.conf
│   └── systemd/{orcha-gateway,orcha-direct-llm,fipai-console}.service + README
└── docs/                        ← 14 个设计/集成/HANDOVER 文档
```

**标注 ★ 的是关键模块**(改这些影响最大):gateway/unified_main.py(对外契约)、agent/agent_gateway.py(对话入口)、
agent/agent_factory.py(模型与沙箱装配)、agent/local_command_sandbox.py(沙箱契约)、agent/session_checkpointer.py(持久化铁律)。

---

## 3. 当前健康度

### 3.1 健康的地方

| 项 | 状态 | 备注 |
|---|---|---|
| 鉴权中间件 | ✅ | JWT (`OAUTH2_HS_SECRET/RS256` + JWKS) → dev fallback (`X-Internal-Token`, `secrets.compare_digest`) → 401/匿名 |
| 12 个 list 端点 | ✅ | 默认裸数组 + `?paginated=true` 拿包装体;`session detail` 改 404 而非误导 200 |
| 双套字段对齐 | ✅ | Agent/Skill/Dataset/Knowledge/Trigger 序列化同时输出用户面字段 + Console `agent_id/owner_type/version_type` 等 |
| Skill 双 execd | ✅ | 执行只读 + `execd-skills-deploy` 可写;`POST /files` 路径分支 |
| 是 production 是 proot 用户隔离 | ✅ | `build_proot_user_bind_args(user_id)` + 每请求 `agent_request_scope` 注入 |
| 是生产是 SQLite / PostgreSQL 双 Checkpointer | ✅ | 工厂分支 + `AGENT_CHECKPOINT_BACKEND` 切换;SQLite 路径禁止删 |
| 会话 SSE | ✅ | `[assistant]` `[tool_call:*]` `[tool_result:*]` + `[start/generating/caption/end]` |
| 健康 / drain / restart | ✅ | `/healthz` `/readyz` `/gateway/status` `/gateway/observability` + `POST /api/admin/restart-agent` |
| Cookie SSO | ✅ | `fip_access_token` 跨 4 service 共享;nginx 单域 + rewrite |
| Console 路由 27 page 已 React 化 | ✅ | M2 完成 |

### 3.2 已知债务

#### D1 — Phase 1 三件工程余量(代码内有 TODO)
| 债务 | 位置 | 现状 |
|---|---|---|
| **两用户 proot 隔离集成测试** | `test/test_proot_user_isolation.py` 6 case(workspace/tmp 各自 alice/bob + env_prefix + 并发 `touch`+`ls`);`@unittest.skipUnless(shutil.which("proot"))` 优雅跳过 | ✅ **2026-10-07 P0-B 修复**:macOS dev 本机 proot 缺 → skip;CI/Linux runner 跑真验证;详见 CHANGELOG §10 |
| **Skill-Agent binding 多对多完整版 UI** | Console `SkillRefDto.agentIds[]` + `sharedCount`;gateway `GET /api/v1/skills/{id}/bindings`;前端 `Skills.jsx` 紫色 "共享" 徽章 + `AgentDetail.jsx` 编辑页徽章 | ✅ **2026-10-07 P1-A 修复**:Console UI 完整显示 binding 多对多;Java AgentServiceTest +5 case;详见 CHANGELOG §12 |
| **`execute_managed.py` 下沉 execd** | `agent/sandbox_scripts/execute_managed.py` + `local_command_sandbox.py` | ✅ **2026-10-07 P1-B 修复**:Agent 侧 `_build_execute_managed_inline_command` + `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` 删除;新增 `SANDBOX_EXECD_NATIVE_CAPTURE` 开关 (默认 off) + `_execd_native_capture(user_id)` 双闸门 + `_extract_native_capture_meta(event)` 协议准备;execd Go 实现待外部;详见 CHANGELOG §13 |
| **按技能 `required_env_keys` 过滤透传 env** | `agent/skill_selection.py` 加 `required_env_keys_for_skill` + `narrow_envs_by_required_keys`;`agent/local_command_sandbox.py` 加 `_skill_required_env_keys` 属性 + `set_skill_required_env_keys` setter + execute payload 窄化 | ✅ **2026-10-07 P1-C 修复**:`DEFAULT_ALWAYS_ON_ENV_KEYS = {MPLCONFIGDIR, PYTHONUNBUFFERED}` 始终保留;`required_env_keys` 来自 Skill SKILL.md frontmatter `metadata.required_env_keys`(JSON list);failing open(老 skill 无声明 → 行为不变);`test_skill_required_env_keys.py` 13 case 全过;详见 CHANGELOG §14 |
| **Exec 前 deny-list 静态扫描** | `local_command_sandbox.py` 加 `DANGEROUS_EXEC_PATTERNS`(14 条 regex)+ `SANDBOX_EXEC_PRE_SCAN` 开关 + `scan_command_for_dangerous_patterns` + `execute()` 拦截 | ✅ **2026-10-07 P0-C 修复**:`exit_code=126` + `[SANDBOX_PRE_SCAN_DENIED]` prefix;`test_exec_pre_scan.py` 22 case;详见 CHANGELOG §11 |

#### D2 — CHANGELOG §8 未完成项(2026-09-01 标记)
| 债务 | 位置 | 现状 |
|---|---|---|
| ~~**Console `filterSkillsForAgent` 改 `agent_ids[]` 匹配**~~ | ~~`agenticorcha-console-web/.../AgentService.filterSkillsForAgent:172~185`~~ | ✅ **2026-10-07 P0-A 修复**:gateway `_serialize_skill` 加 `agent_ids[]` 字段 + console SkillDto.agentIds + filter 改 contains;详见 CHANGELOG §6.7 |
| **JWT 端到端实测** | 文档 | 另一个 agent JWT 接入完成前不能完整 e2e |
| **Skill-Agent binding 表 + Trigger 表 PG 迁移** | `db/models.py` | 当前仅 SQLite,生产 PG 端需手动 `CREATE TABLE` |
| **生产 PG 部署** | `DATABASE_URL` env | dev SQLite,生产需 `postgresql+psycopg://...` |
| **`Console ↔ Orcha` 双源码路径** | `02AgenticOrchaConsole/agenticorcha-console-web` 主路径 + `~/nxdata/...` 历史备份(包名 `com.nxin`) | 改配置必须改主路径,否则 jar 不生效(老坑) |

#### D3 — Console 27 占位 page → 真实数据接通
- 现状:page 已 React 化,但仅前端壳 + 占位 mock,大量 endpoint 还是 hardcoded
- 改造空间最大(类似 DataCognis Phase 12-23 后端接通系列)
- 影响:运营控制台"能不能用"的决定性项
- **2026-10-07 P2-A.1 已接通 5/20 占位页**:Models / Datasets / Knowledge / DashboardToken / DashboardAnalytics(后端 FULL coverage 的 5 个,通过 `X 2.jsx` → `X.jsx` swap 一步到位,详见 CHANGELOG §15)
- **2026-10-07 P2-A.2 已接通 10/15 剩余占位页**:Channels / Mcp(新建 `FipChannelClient` + `FipMcpClient` + DTO 重对齐 gateway schema)+ Tenants / Audit / AuditExport / Tools / Components / Scheduler / Users / Permissions(后端已 PG-backed,直接 swap)。AuditExport path 修正 `/api/v1/export/{table}` → `/api/v1/audit/export/{table}`(对齐 Java `AuditExportController`);`services/api.js` 新增 `getRaw(path)` 给 blob 下载。新增 `FipChannelClientWireMockTest` + `FipMcpClientWireMockTest` 各 9 case;重写 `ChannelControllerWireMockTest` + `McpServerControllerWireMockTest` 各 7 case 覆盖 gateway stub 行为;全量 WireMock 测试 31 class / 161 case 全过;详见 CHANGELOG §16
- **2026-10-07 P2-A.3 已接通 5/5 剩余占位页**:RuntimeOverview / RuntimeLogs / Gateway / Memory / Optimize(全部为 frontend-only swap,`X 2.jsx` 候选齐全 5-12 KB,所有调用的 endpoint 已存在 — Java 5 个 runtime controller 已 Phase 5 实现 + gateway `/api/v1/{sessions,agents,skills,eval/runs}` + `/api/admin/drain/*` 已 2026-09 第一批接通)。**0 个新 gateway route / 0 个新 Fip*Client / 0 个 Java 改动**。`pnpm build` ✓ 83 modules,1.02s,bundle 370 KB;全量 WireMock 31 class / 161 case 全过;详见 CHANGELOG §17
- **2026-10-07 P2-A.4 共享 UI 原语上线**:`useApi` hook + `Loading`/`Empty`/`ErrorState`/`InlineMessage` 4 个共享组件,Memory.jsx 改为教学样本(-9 行样板,视觉与之前一致)。**不强制替换已接通 19 page** — 替换留 P2-A.5 扫尾。`pnpm build` ✓ 87 modules,1.04s,bundle 371 KB;详见 CHANGELOG §18
- **2026-10-07 P2-A.5 全部 page 迁移到共享原语**:28 个已接通 page(Dashboard 3 + Builder 15 + Platform 5 + Runtime 5)全部改用 `useApi` hook + 共享展示组件。`pnpm build` ✓ 88 modules,1.03s,JS 367 KB / gzip 92 KB(§18 末 371 KB → 367 KB,净省 4 KB = 删 ~400 行样板 + 加 ~60 行 hook/组件);Memory.jsx 教学样本已在 §18 完成不重复;详见 CHANGELOG §19。**P2-A 全部完成(§15 → §16 → §17 → §18 → §19)**

#### D4 — Phase 4 平台增强
| 项 | 状态 |
|---|---|
| Exec 前静态扫描 (allowlist / 禁止嵌套脚本) | 文档提了,代码无 |
| 用户记忆 Redis (`memory:{user_id}`) | 文档提了,代码无 |
| 可观测性 / 计费 / 限流 | 部分(已有 /gateway/observability + /api/admin/*),生产级还差 |
| 热池 / 降低冷启动 | Phase 3 唤醒配合 |

#### D5 — Phase 3 规模化多沙箱(K8s)
- 设计已写在 [scaled-sandbox-design.md](docs/scaled-sandbox-design.md)
- `SANDBOX_MODE` 工厂分支未实现;运行时固定 shared
- 私有化部署不需要,公有云正式才需要
- **当前私有化部署不要先上**

#### D6 — REVIEW.md §六 标 "待处理" 的两项
- SQLite → PostgreSQL checkpointer(实际 `AGENT_CHECKPOINT_BACKEND=postgres` 已支持,但生产需实跑验证)
- `front_proxy` 与 `unified_main` 合并(实际是 M3 nginx 单域 + 双 9998/8088 已共存,职责清晰;不必合)

---

## 4. 路线建议(优先级 P0 → P2)

### P0 — 短平快,1-2 天可做完

#### P0-A 修 Console `filterSkillsForAgent` 共享 skill bug ✅ (2026-10-07)
- 范围: `console-backend/.../AgentService.java:172~185` + 加 `SkillBinding` `agents[]` 序列化字段
- 期望改动: ≤ 50 行 + 1 个 JUnit
- 价值: 立刻修影响 6 个 agent 的 UI 显示完整;CHANGELOG §8.1
- 风险: 需前端 React 拿到 `agents[]` 后改 filter;可能 SPA 端要同步改
- **落地**: gateway `_serialize_skill` 加 `agent_ids[]` 参数 + console SkillDto.agentIds + filter contains;CHANGELOG §6.7 / ANALYSIS.md D2

#### P0-B 两用户 proot 隔离集成测试 ✅ (2026-10-07)
- 范围: 新建 `test/test_proot_user_isolation.py`(参考 [PROJECT-ROADMAP §Phase 1 余量](docs/project-roadmap.md))
- 期望改动: ≤ 80 行 Python(并发跑两 execd,验证 `/workspace` 与 `/tmp` 互不可见)
- 价值: 覆盖"两个用户并发"能力的最后一块缺口;私有化部署的承诺
- 风险: 测试需要真实 docker compose 起 sandbox 镜像;需在 CI 环境补 doc
- **落地**: 6 case + `threading.Barrier(2)` 并发;macOS dev 优雅 skip;CI/Linux runner 跑真验证;CHANGELOG §10 / ANALYSIS.md D1

#### P0-C Phase 4 静态扫描(Exec 前 allowlist) ✅ (2026-10-07)
- 范围: 在 `local_command_sandbox.py` 加 `SANDBOX_EXEC_PRE_SCAN=1` 开关,挡危险 shell(curl | bash、`rm -rf /`、`mkfs` 等)
- 期望改动: ≤ 100 行 + 拒绝模式清单
- 价值: 模型调出危险命令的安全护栏;Phase 4 第一个落地项
- 风险: allowlist 维护成本 + 误杀(技能脚本可能用到的命令);先做"明确禁止"清单,不要做"白名单"
- **落地**: 14 条 regex(rm -rf / / mkfs.* / curl|bash / fork bomb / dd /dev/sd* / system state / chmod 000 / chown -R /)+ `execute()` 在 empty-string 校验后立即拦截,返 exit_code=126 + `[SANDBOX_PRE_SCAN_DENIED]` prefix + pattern 标签 + command preview;`SANDBOX_EXEC_PRE_SCAN` env 默认 off,运维显式打开;fork bomb 要求 pipe + `&` 同时出现以避免误杀合法 `ls() { ls | wc -l; }`;`test/test_exec_pre_scan.py` 22 case;CHANGELOG §11 / ANALYSIS.md D4

### P1 — 1 周可做

#### P1-A Skill-Agent binding 多对多(完整版)
- 范围: Console `SkillBinding` 改多对多(join 表去重);Python 端 `agent_ids[]` 序列化
- 期望改动: 中(改 3 张表 + 6 个 endpoint)
- 价值: 修 P0-A 后剩下的 shared skill 完整 UI
- 依赖: P0-A

#### P1-B `execute_managed` 下沉 execd ✅ (2026-10-07)
- 范围: Agent 侧拆内联 fallback + execd-native capture 协议准备(execd Go 二进制不在本仓,留给外部)
- 期望改动: 中(改 execd Go 代码 + Agent 侧减少 import)
- 价值: 减少每条 execute 多一个 Python 子进程(性能);长期静态扫描的可观测入口
- 风险: 改二进制;需要 execd 重建 + 灰度
- **落地**: 删除 `_build_execute_managed_inline_command` (~280 行 Python heredoc) + `SANDBOX_EXECUTE_MANAGED_INLINE_FALLBACK` env 统一走 `sandbox_scripts/execute_managed.py`;新增 `SANDBOX_EXECD_NATIVE_CAPTURE` 开关 (默认 off) + `execd_native_capture_enabled_from_environment()` + `_execd_native_capture(user_id)` 双闸门;当 on 时 `execute()` 跳过 Python 包装,改为 `/command` payload 投递 `capture_output` 块 (`max_chars` / `max_lines` / `stdout_path` / `stderr_path` / `meta_event_type`);SSE 循环新增 `_extract_native_capture_meta(event)` 处理 `{"type": "execute_output_meta", ...}` 事件,dict 形态与 `_parse_execute_output_meta()` 同构;`test_execute_time_footer.py` +6 case;`docs/execute-managed-execd.md` 全量重写(协议 + 迁移注意);CHANGELOG §13

#### P1-C 按技能 `required_env_keys` 过滤透传 env ✅ (2026-10-07)
- 范围: `skill_selection.py` 加 `required_env_keys` 校验;`local_command_sandbox.py` execute 时按当前技能收窄 `SANDBOX_ENVS`
- 期望改动: 小(< 50 行 + 单测)
- 价值: 沙箱 env 最小权限原则;防止 env 泄漏到不该有的技能
- **落地**: `skill_selection.py` +`required_env_keys_for_skill(metadata)`(解析 `metadata.required_env_keys` JSON list,failing open)+ `narrow_envs_by_required_keys(envs, required_keys, *, always_on_keys)`(filter `required_keys ∪ DEFAULT_ALWAYS_ON_ENV_KEYS`,空 required → 全量)+ `SkillRequiredEnvKeys` TypedDict + `DEFAULT_ALWAYS_ON_ENV_KEYS = frozenset({"MPLCONFIGDIR", "PYTHONUNBUFFERED"})`;`local_command_sandbox.py` + `_skill_required_env_keys` 属性 + `set_skill_required_env_keys(keys)` setter(strip 空白 + dedupe → frozenset);`execute()` payload 段在 `_skill_required_env_keys` 非空时 narrow `merged_envs`;`test_skill_required_env_keys.py` 13 case 全过(`RequiredEnvKeysFromMetadata` 5 + `NarrowEnvsByRequiredKeys` 5 + `LocalCommandSandboxEnvNarrowing` 3);CHANGELOG §14

### P2 — 1-2 周专项

#### P2-A Console 27 占位 page 真实数据接通 (P2-A.1 ✅ 2026-10-07,P2-A.2 ✅ 2026-10-07,P2-A.3 ✅ 2026-10-07,P2-A.4 ✅ 2026-10-07,P2-A.5 ✅ 2026-10-07)
- 范围: 后端 API 通(类似 DataCognis Phase 12-23);前端调真接口 + loading/error/empty 态
- 价值: 运营控制台能不能用的决定性项
- 风险: 工作量大,需要专人对接
- **P2-A.1 落地(2026-10-07)**: 后端 FULL coverage 的 5 个占位 page 通过 `X 2.jsx` → `X.jsx` swap 一步接通(Models / Datasets / Knowledge / DashboardToken / DashboardAnalytics),前端 5 个 200 字节 placeholder 替换为 4-15 KB wired 实现,App.jsx import 路径不变;`pnpm build` 83 modules transformed ✓;CHANGELOG §15;剩余 15 个 page 按 P2-A.2/P2-A.3 接通
- **P2-A.2 落地(2026-10-07)**: 后端缺口的 10 个 page 接通。Channels / Mcp 新建 `FipChannelClient` + `FipMcpClient`(各 6 method,@CircuitBreaker + @Retry 套 `FipFallbacks`),DTO 重对齐 gateway `_serialize_channel()` / `_serialize_mcp()` schema;其余 8 个(Tenants / Audit / AuditExport / Tools / Components / Scheduler / Users / Permissions)后端已 PG-backed,直接 swap。AuditExport path 修正;`api.getRaw()` 新增;`ChannelControllerWireMockTest` + `McpServerControllerWireMockTest` 重写(各 7 case),新增 `FipChannelClientWireMockTest` + `FipMcpClientWireMockTest`(各 9 case);全量 WireMock 31 class / 161 case 全过;CHANGELOG §16。剩余 5 个 runtime page(RuntimeOverview / RuntimeLogs / Gateway / Memory / Optimize)P2-A.3 从零写
- **P2-A.3 落地(2026-10-07)**: 5 个 runtime page 接通,**0 个新 gateway route / 0 个新 Fip*Client / 0 个 Java 改动**。所有 page 调用的 endpoint 都已存在(Java `RuntimeOverviewController` / `RuntimeLogController` 已有 Phase 5 + gateway `/api/v1/{sessions,agents,skills,eval/runs}` + `/api/admin/drain/*`)。`pnpm build` ✓ 83 modules,1.02s,bundle 370 KB;全量 WireMock 31 class / 161 case 全过;CHANGELOG §17。**总占位 20/20 已全部接通**。剩余 P2-A.4(共享 UI 原语)+ P2-A.5(已接通 8 page 重构到 useApi)
- **P2-A.4 落地(2026-10-07)**: 共享 UI 原语上线。`useApi` hook(GET race-safe,带 reload/setData)+ `Loading` / `Empty`(双模式 块级/表格行)/ `ErrorState`(带可选重试)/ `InlineMessage`(success/info/warn/error 四态)。`Memory.jsx` 改为教学样本:删 useEffect + cancelled 样板(13 行),错误态用 `<ErrorState>` 带重试,加载态用 `<Loading>`,空态用 `<Empty colSpan>`,派生数据 `useMemo` 缓存。行数 153 → 144(-9 行),视觉一致。**不强制替换 19 个已接通 page** — 替换留 P2-A.5。`pnpm build` ✓ 87 modules,1.04s,bundle 371 KB;CHANGELOG §18
- **P2-A.5 落地(2026-10-07)**: 28 个已接通 page 全部改用 `useApi` + 共享展示组件。5 类迁移模式:(A) 单 fetch + 简单 path — 17 个 page;(B) 派生 path(filter-based,useMemo)— 4 个 page(Audit / ConfigCenter / RuntimeLogs / Tenants);(C) 多 fetch(独立 endpoint,组合 loading)— 5 个 page(Channels / Tools / Components / Gateway / Optimize);(D) 必须并行等待(AgentDetail)— 保留 `Promise.all`,但 render 部分统一用共享组件;(E) 表单-only(无 fetch)— 2 个 page(AgentCreate / AuditExport),仅提交反馈改 `<InlineMessage>`。**0 个新文件,0 个新 hook,纯重构**。净省 ~340 行样板 + bundle 371 KB → 367 KB。**P2-A 全部完成**。CHANGELOG §19

#### P2-B M6 部署 + 浏览器验收
- 范围: Console Vite dist 上线 → nginx reload → systemd unit 启停顺序验证 → 浏览器 e2e(C-E2E-1 ~ 11)
- 价值: 合并成果的最终验收
- 依赖: P2-A 大部分完成

#### P2-C 生产 PG 部署 + Skill-Agent/Trigger PG schema 迁移
- 范围: `docker/postgres/` compose 启 PG + Agent env 切 `AGENT_CHECKPOINT_BACKEND=postgres` + `alembic` 自动建表
- 价值: dev → 生产关键一步

### P3 — 战略不进(优先级低 / 收益有限)

#### P3-A Phase 3 K8s per-user 沙箱
- 当前私有化不需要;公有云正式再启动;设计已写好
- 触发条件: 客户租户规模 > 50 或强合规要求进程级隔离

#### P3-B Phase 4 用户记忆 Redis / 静态扫描下沉 / 可观测性升级
- 长期增强,不影响主流程

---

## 5. 风险与依赖

| 风险 | 影响 | 缓解 |
|---|---|---|
| 私有化部署退路:Phase 1 单沙箱资源上限 | 用户并发受限 | Phase 3 K8s 是远期备选;先做 P0-B 集成测试验证上限 |
| 沙箱 `execute` 性能瓶颈(proot + execd) | 大 stdout + 高频调用 | ✅ P1-B Agent 侧 inline fallback 删除 + execd-native 协议就绪;execd 落地后每条 execute 省 1 个 Python 子进程;短期沙箱侧 stdout 截断已 OK |
| 技能二进制内嵌 API Key(fast-search / upload ldflags) | 内网信任模型;若被反编译可读 | 长期:运行时注入 / 按用户分发;短期:限制技能分发渠道 |
| Console 双源码路径 | 改配置改错路径 | 只改 `02AgenticOrchaConsole/agenticorcha-console-web` 主路径;CI 加 lint 拒绝 `com.nxin` 包 |
| SQLite checkpointer 误删 | 会话丢失铁律 | 加 CI:禁止删 `agent/session_checkpointer.py` sqlite 分支 |
| Python 3.10 兼容性历史问题 | 已修复 28 个 `.py` 加 `from __future__ import annotations` | 加 ruff rule `UP006`(内置泛型)强制 |
| `deepagents==0.6.11` 升级 | filesystem 工具 + SkillsMiddleware 回归 | 锁版本;升级走专门 PR + 回归测试 |

---

## 6. 不要在本仓库做的事(职责边界)

| 不要做 | 为什么 |
|---|---|
| JWT 鉴权 / 解析 | 前置服务(Partner)负责;本仓库信任请求中的 `env.userId` |
| 权益 / 购买 / 配额 | 前置服务;本仓库不感知 |
| 意图识别 / 推荐 skill | 前置服务;不写 `SkillRoutingMiddleware` |
| 删 SQLite checkpointer | 铁律;PG 永远并列分支 |
| 按用户缓存 `LocalCommandSandbox` / 在实例上 `set_visible_skills` 后并发复用 | 必须每请求 `agent_request_scope`(详见 [HANDOVER §11](docs/HANDOVER.md)) |
| 改 sandbox / middleware / filesystem 时只改 sync 不改 async | 线上默认走 `aread/aexecute/awrap_tool_call`;sync/async 必须成对改(`.cursor/rules/tool-sync-async.mdc`) |
| 让模型重试 HTTP 4xx/5xx | 技能脚本应 stderr 打 `[ERROR]`,命令末尾加 `2>&1` |
| 让产物 / stdout 带表情符号 | Windows 兼容 |
| 在 prompt 里写业务身份 | 业务身份从 `/tmp/runtime/requests/req.json` 读 |

---

## 7. 接手第一周检查清单(快速版)

1. 跑通 `bash start.sh dev` + `curl http://localhost:9998/health`(全栈启动验证)
2. 跑 `.venv-cursor/bin/python -m unittest discover -s test`(注意不能 `python -m unittest test.xxx` 会冲突)
3. 确认 `opensandbox/execd`、`opensandbox/proot`、`python-lib/`、`skills/`、`config/models.json`、`docker/.env` 都到位(gitignore,需运维拷一份)
4. 看 [CHANGELOG §7 验证命令](docs/CHANGELOG.md):6 个 curl 预期输出对得上
5. 看本文件 §3.2 D2:6 项未完成项是接手后第一周应优先挑的入口

---

## 8. 文档索引(按使用频率)

| 何时读 | 文档 |
|---|---|
| 第一次接手 | [README.md](README.md) → [HANDOVER.md](docs/HANDOVER.md) |
| 改 gateway 契约 / list 序列化 | [docs/CHANGELOG.md](docs/CHANGELOG.md) §1-6 + [AGENTICORCHA-CONSOLE-INTEGRATION-CONTRACT.md](docs/AGENTICORCHA-CONSOLE-INTEGRATION-CONTRACT.md) |
| 合并后 nginx / SSO / systemd | [docs/architecture-product.md](docs/architecture-product.md) |
| 沙箱编排(proot / 双 execd) | [docs/agent-exec-orchestrator-design.md](docs/agent-exec-orchestrator-design.md) |
| 阶段规划 + Phase 3/4 入口 | [docs/project-roadmap.md](docs/project-roadmap.md) |
| 技能治理 | [docs/skill-governance.md](docs/skill-governance.md) |
| 重启 / drain | [docs/graceful-shutdown-gateway.md](docs/graceful-shutdown-gateway.md) |
| K8s 多沙箱(战略不进) | [docs/scaled-sandbox-design.md](docs/scaled-sandbox-design.md) |
| 大输出管控下沉 | [docs/execute-managed-execd.md](docs/execute-managed-execd.md) |
| `req.json` 只读卷 | [docs/request-context-readonly.md](docs/request-context-readonly.md) |
| 历史 code review | [REVIEW.md](REVIEW.md)(2026-08-18,大部分已修) |

---

## 9. 触发本文件更新的时机

本文件是 forward-looking 分析,不是 status 快照(对照 DataCognis STATUS.md 是按 Phase 累积写的)。
更新触发条件:

- 完成 P0/P1 任一项后:把状态从"未做"改"已完成(YYYY-MM-DD)",引用 commit hash
- Phase 3 K8s 真正启动时:加新章节
- Console 27 page 真实数据接通达到 50% 时:加新章节
- 主架构变更(如 Python 网关合并、Java 接入):重写 §2