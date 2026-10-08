"""Seed 数据 — 把当前 hardcoded mock 搬进 SQLite / Postgres。

idempotent 策略:
- SQLite (dev): force=True → 先清表再填。每次重启都重建干净数据。
- Postgres (prod): force=False → INSERT ... ON CONFLICT DO NOTHING。
  已有行不动,缺的补上,可冷启动也可重启。

调用方式:
    python -m db.seed              # 按 DATABASE_URL 自动判 SQLite vs PG
    python -m db.seed --target=pg  # 强制 PG 幂等路径(force=False)
    python -m db.seed --target=sqlite  # 强制 SQLite 重建路径(force=True)
"""

from __future__ import annotations

from datetime import datetime, timedelta

from .database import get_database_url, init_db, session_scope
from .models import (
    Agent,
    Artifact,
    Channel,
    ConfigKV,
    EvalResult,
    EvalRun,
    LlmConfig,
    McpServer,
    Message,
    Notification,
    Resource,
    Session,
    Skill,
    SkillBinding,
    Task,
    Tenant,
    TokenUsage,
    Trigger,
    User,
)


def _dt(s: str) -> datetime:
    """解析 'YYYY-MM-DD HH:MM' 字符串为 naive datetime。"""
    return datetime.strptime(s, "%Y-%m-%d %H:%M")


def _is_pg() -> bool:
    """当前 DB 是否 Postgres(用于切 PG 幂等路径)。"""
    return get_database_url().startswith(("postgresql://", "postgresql+psycopg://"))


def _idempotent_add_all(s, model_cls, orm_objs: list) -> None:
    """根据 dialect 选择插入路径:
    - Postgres:  ON CONFLICT DO NOTHING(已有行跳过)
    - SQLite:    s.add_all()(依赖上游 force=True 清表路径)

    orm_objs 是已构造好的 ORM 对象(本函数只取字段值,不重用对象)。

    PG 路径处理逻辑:
    - NOT NULL 列 + ORM 对象上值为 None → 跳过该列,让 PG 的 server_default / 列 default 接管
      (典型:created_at、updated_at)。SQLAlchemy ORM 的 default=_utcnow 是 client-side,
      pg_insert 不走 ORM pipeline,所以此处手工跳过。
    - nullable 列 + 值 None → 显式送 None → PG 接 NULL
    - 其他列 → 送 ORM 对象上的实际值
    """
    if not orm_objs:
        return
    if _is_pg():
        from sqlalchemy.dialects.postgresql import insert as pg_insert
        rows = []
        for o in orm_objs:
            d = {}
            for col in model_cls.__table__.columns:
                v = getattr(o, col.name, None)
                # NOT NULL 但 ORM 没填 → 不送,让 PG 列 default / server_default 接管
                if v is None and not col.nullable:
                    continue
                d[col.name] = v
            rows.append(d)
        stmt = pg_insert(model_cls.__table__).values(rows).on_conflict_do_nothing()
        s.execute(stmt)
    else:
        s.add_all(orm_objs)


def seed_all(*, force: bool = True) -> None:
    """填充全部 10 张表。

    Args:
        force: True 时先清表(SQLite 行为);PG 永远走幂等路径(force 参数对 PG 无效)。
    """
    init_db()
    is_pg = _is_pg()
    # PG 永远不清表 — force 仅控制 SQLite 行为
    effective_force = force and not is_pg

    with session_scope() as s:
        if effective_force:
            # 按外键反序清（避免 cascade 不全导致失败）— 仅 SQLite dev
            for cls in (
                TokenUsage, Message, Session,
                EvalResult, EvalRun,
                ConfigKV, Channel, McpServer, Tenant,
                SkillBinding, Trigger, Notification, Task, Artifact,
                LlmConfig, Resource, Skill, Agent, User,
            ):
                s.query(cls).delete()
            s.commit()

        # ── users ────────────────────────────────────────────────
        users = [
            User(
                id=1,
                username="admin",
                display_name="管理员",
                email="admin@nongxin.local",
                role="admin",
                avatar="fa-user-shield",
                avatar_color="#7C3AED",
            ),
            User(
                id=2,
                username="analyst",
                display_name="数据分析师",
                email="analyst@nongxin.local",
                role="user",
                avatar="fa-user-tie",
                avatar_color="#0EA5E9",
            ),
        ]
        _idempotent_add_all(s, User, users)
        # 显式 flush:token_usage / sessions.user_id 等下游表有 FK → users,
        # autoflush=False 下 commit 不会按依赖排序,这里先 flush 落库
        if not is_pg:
            s.flush()

        # ── tenants ─────────────────────────────────────────────
        import json as _json
        tenants = [
            Tenant(
                id=1,
                name="default",
                display_name="默认租户",
                plan="enterprise",
                status="active",
                quota_config=_json.dumps({
                    "tokens_per_day": 5_000_000,
                    "agents_max": 50,
                    "sessions_per_month": 100_000,
                }, ensure_ascii=False),
                billing_email="ops@nongxin.local",
                contact_name="平台管理员",
                note="dev 单租户基线",
            ),
            Tenant(
                id=2,
                name="demo-corp",
                display_name="Demo 公司",
                plan="pro",
                status="active",
                quota_config=_json.dumps({
                    "tokens_per_day": 500_000,
                    "agents_max": 10,
                    "sessions_per_month": 10_000,
                }, ensure_ascii=False),
                billing_email="ops@demo-corp.local",
                contact_name="李四",
            ),
            Tenant(
                id=3,
                name="beta-test",
                display_name="Beta 客户",
                plan="starter",
                status="suspended",
                quota_config=_json.dumps({
                    "tokens_per_day": 100_000,
                    "agents_max": 3,
                }, ensure_ascii=False),
                billing_email="contact@beta.local",
                note="试用账号 · 暂停等续费",
            ),
        ]
        _idempotent_add_all(s, Tenant, tenants)

        # ── mcp_servers ──────────────────────────────────────────
        mcp_servers = [
            McpServer(
                id=1,
                name="filesystem",
                display_name="本地文件系统",
                description="本地文件系统读写(stdio)",
                transport="stdio",
                url=None,
                env_config='{"command": "npx", "args": ["-y", "@modelcontextprotocol/server-filesystem", "/tmp"]}',
                tools_json='[{"name": "read_file", "description": "读取文件"}, {"name": "write_file", "description": "写文件"}]',
                enabled=True, status="healthy",
            ),
            McpServer(
                id=2,
                name="github",
                display_name="GitHub API",
                description="GitHub issues / PR / repo(sse)",
                transport="sse",
                url="http://mcp-github.local:8080/sse",
                tools_json='[{"name": "create_issue"}, {"name": "list_repos"}]',
                enabled=True, status="unknown",
            ),
            McpServer(
                id=3,
                name="web-fetch",
                display_name="Web 抓取",
                description="HTTP 抓取(http)",
                transport="http",
                url="http://mcp-fetch.local:9090",
                tools_json='[]',
                enabled=False, status="unconfigured",
                last_error="禁用 · 待启用",
            ),
        ]
        _idempotent_add_all(s, McpServer, mcp_servers)

        # ── channels ─────────────────────────────────────────────
        channels = [
            Channel(
                id=1,
                name="ops-webhook",
                display_name="Ops Webhook",
                type="webhook",
                config_json='{"url": "https://hooks.ops.example/agent"}',
                agents_json='["销售分析", "周报生成"]',
                enabled=True, status="healthy",
                note="Agent 输出回传运维平台",
            ),
            Channel(
                id=2,
                name="dev-slack",
                display_name="Dev #agents 频道",
                type="slack",
                config_json='{"token": "xoxb-***", "channel": "#agents"}',
                agents_json='["销售分析", "财报解读", "智能客服"]',
                enabled=True, status="unknown",
            ),
            Channel(
                id=3,
                name="alerts-email",
                display_name="报警邮件",
                type="email",
                config_json='{"smtp": "smtp.example.com", "from": "alert@example.com", "to": ["ops@example.com"]}',
                agents_json='["运维助手"]',
                enabled=False, status="unconfigured",
                last_error="禁用 · 等待 SMTP 测试通过",
            ),
        ]
        _idempotent_add_all(s, Channel, channels)

        # ── config_kv ───────────────────────────────────────────
        config_kvs = [
            ConfigKV(
                id=1,
                key="rag.chunk_size",
                value="512",
                value_type="int",
                category="rag",
                description="RAG 文档切块大小(字符)",
            ),
            ConfigKV(
                id=2,
                key="rag.top_k",
                value="5",
                value_type="int",
                category="rag",
                description="RAG 召回 top_k",
            ),
            ConfigKV(
                id=3,
                key="feature.new_agent_v3_enabled",
                value="true",
                value_type="bool",
                category="feature",
                description="新 Agent v3 上线开关(灰度用)",
            ),
            ConfigKV(
                id=4,
                key="feature.competitor_canary_percent",
                value="10",
                value_type="int",
                category="feature",
                description="竞品监控灰度比例 (%)",
            ),
            ConfigKV(
                id=5,
                key="limit.daily_tokens_per_user",
                value="100000",
                value_type="int",
                category="limit",
                description="每用户每日 Token 上限",
            ),
            ConfigKV(
                id=6,
                key="alert.slow_query_ms",
                value="3000",
                value_type="int",
                category="alert",
                description="慢查询阈值(ms)",
            ),
            ConfigKV(
                id=7,
                key="llm.primary_model",
                value="claude-3-5-sonnet",
                value_type="str",
                category="llm",
                description="主 LLM 模型 ID",
            ),
            ConfigKV(
                id=8,
                key="llm.fallback_api_key",
                value="sk-xxxx-placeholder",
                value_type="str",
                category="llm",
                is_secret=True,
                description="备用 LLM API Key(secret)",
            ),
        ]
        _idempotent_add_all(s, ConfigKV, config_kvs)

        # ── eval_runs + eval_results ────────────────────────────
        # 两条历史 eval run 撑起 Optimize 页右边的表格
        now = datetime.utcnow()
        eval_runs = [
            EvalRun(
                id=1,
                name="销售分析 baseline v3.0",
                target_kind="agent",
                target_id=1,
                target_name="销售分析",
                dataset_name="qa-50",
                dataset_size=50,
                dataset_passed=42,
                score=82,
                metrics_json='{"avg_score": 82, "pass_rate": 84.0, "latency_p50_ms": 1200}',
                status="completed",
                triggered_by="scheduled",
                started_at=now - timedelta(days=2),
                finished_at=now - timedelta(days=2, hours=-1),
                created_at=now - timedelta(days=2),
                note="上周基线",
            ),
            EvalRun(
                id=2,
                name="智能客服 regression check",
                target_kind="agent",
                target_id=4,
                target_name="智能客服",
                dataset_name="regression-100",
                dataset_size=100,
                dataset_passed=68,
                score=72,
                metrics_json='{"avg_score": 72, "pass_rate": 68.0, "latency_p50_ms": 800}',
                status="completed",
                triggered_by="console",
                started_at=now - timedelta(days=1),
                finished_at=now - timedelta(days=1, hours=-1),
                created_at=now - timedelta(days=1),
                note="回归测试 — 略微下滑",
            ),
        ]
        _idempotent_add_all(s, EvalRun, eval_runs)
        if not is_pg:
            s.flush()
        eval_results = [
            EvalResult(
                run_id=1, case_id="q1", question="上月华东销售?",
                expected="华东 上月 销售", actual="上月华东销售约 1.2 亿,环比增长 8%。",
                score=100, passed=True, latency_ms=1100, tokens_used=420,
            ),
            EvalResult(
                run_id=1, case_id="q2", question="top10 产品?",
                expected="top10 产品", actual="top10 产品贡献了 60% 的 GMV。",
                score=100, passed=True, latency_ms=1300, tokens_used=510,
            ),
            EvalResult(
                run_id=1, case_id="q3", question="客户总数?",
                expected="客户 总数", actual="目前活跃客户 12.4 万。",
                score=80, passed=True, latency_ms=950, tokens_used=380,
            ),
            EvalResult(
                run_id=2, case_id="r1", question="退货流程?",
                expected="退货 流程 时效", actual="退货流程需要 3 个工作日。",
                score=80, passed=True, latency_ms=700, tokens_used=290,
            ),
            EvalResult(
                run_id=2, case_id="r2", question="发票申请?",
                expected="发票 申请 流程", actual="可以申请电子发票。",
                score=50, passed=False, latency_ms=800, tokens_used=310,
            ),
        ]
        _idempotent_add_all(s, EvalResult, eval_results)

        # ── agents ───────────────────────────────────────────────
        # 与原 mock 颜色循环对应，前端期望 8 个
        agent_data = [
            ("销售分析",     "从历史订单和区域数据中挖掘销售趋势，自动生成图表与解读", "fa-chart-line",     "#FEF3C7", "#D97706", "数据查询"),
            ("财报解读",     "上传财务报表，自动解读关键指标并回答您的问题",        "fa-file-invoice-dollar", "#E0F2FE", "#0EA5E9", "财务分析"),
            ("周报生成",     "自动生成周报 PPT/Word，支持自定义模板",                  "fa-file-powerpoint", "#FEF2F2", "#DC2626", "内容生成"),
            ("智能客服",     "7x24 自动应答，处理常见问题并升级复杂工单",              "fa-headset",      "#FCE7F3", "#DB2777", "客户服务"),
            ("运维助手",     "日志检索 + 异常排查 + 故障恢复建议",                     "fa-server",       "#E0E7FF", "#4F46E5", "运维支持"),
            ("舆情分析",     "实时抓取公开舆情并按情感分类，输出风险评级",              "fa-bullhorn",     "#F5F3FF", "#7C3AED", "市场分析"),
            ("数据脱敏",     "识别敏感字段，按规则脱敏，输出脱敏报告",                  "fa-shield-alt",   "#ECFDF5", "#059669", "数据治理"),
            ("竞品监控",     "竞品价格/活动/上新监控，每日推送差异摘要",                "fa-binoculars",   "#FFF7ED", "#F97316", "市场分析"),
        ]
        agents = [
            Agent(
                id=i, name=name, description=desc, icon=icon, bg=bg, color=color,
                status="active", category=cat, sort_order=i,
            )
            for i, (name, desc, icon, bg, color, cat) in enumerate(agent_data, start=1)
        ]
        _idempotent_add_all(s, Agent, agents)

        # ── skills ───────────────────────────────────────────────
        skill_data = [
            ("fast-search",   "快速搜索",     "从知识库快速检索相关内容，支持全文搜索和语义匹配", "fa-search",       "#FEF3C7", "#D97706",  6, "数据查询"),
            ("sql-query",     "SQL 查询",    "从数据集中查询结构化数据，支持复杂 SQL 语句",       "fa-database",     "#E0F2FE", "#0EA5E9",  5, "数据查询"),
            ("weekly-report", "周报生成",    "自动生成周报 PPT/Word，支持自定义模板",            "fa-file-powerpoint", "#FEF2F2", "#DC2626", 4, "内容生成"),
            ("chart-maker",   "图表绘制",    "自然语言描述生成 ECharts 图表，支持 12 种图",       "fa-chart-bar",    "#FCE7F3", "#DB2777",  9, "可视化"),
            ("kb-rag",        "知识库问答",  "基于 RAGFlow/ZSK 的检索增强问答",                 "fa-book-open",    "#E0E7FF", "#4F46E5",  7, "数据查询"),
            ("doc-summary",   "文档摘要",    "PDF/Word 长文档一键摘要，支持自定义长度",          "fa-file-alt",     "#F5F3FF", "#7C3AED",  3, "内容生成"),
            ("email-draft",   "邮件起草",    "按场景自动起草邮件，支持中英双语",                  "fa-envelope",     "#FFF7ED", "#F97316",  2, "办公"),
            ("image-vision",  "图像识别",    "识别图片中的实体/文字/表格，输出结构化 JSON",       "fa-eye",          "#ECFDF5", "#059669",  1, "多模态"),
        ]
        skills = [
            Skill(
                id=i, name=name, name_cn=name_cn, description=desc,
                icon=icon, bg=bg, color=color,
                usage_count=usage, category=cat, status="active",
            )
            for i, (name, name_cn, desc, icon, bg, color, usage, cat) in enumerate(skill_data, start=1)
        ]
        _idempotent_add_all(s, Skill, skills)

        # ── skill_bindings（agent ↔ skill 多对多）──────────────────────
        # 设计原则：每个 agent 绑 2~3 个核心技能，匹配其业务场景。
        # 注意：dev 阶段 unified /api/v1/skills 走「首个 binding 胜出」策略
        # （详见 unified_main._serialize_skill 调用处注释），因此每个 skill
        # 的首个绑定 agent 应是该 skill 最相关的 agent。
        binding_data = [
            # agent_id, skill_id
            (1, 1), (1, 2), (1, 4),     # 销售分析 → fast-search + sql-query + chart-maker
            (3, 6),                     # doc-summary 周报最常用（首个 binding 给 agent 3）
            (3, 3), (3, 7),             # 周报生成 → weekly-report + email-draft
            (2, 5), (2, 2), (2, 6),     # 财报解读 → kb-rag + sql-query + doc-summary
            (4, 5), (4, 1),             # 智能客服 → kb-rag（首个）+ fast-search
            (5, 1), (5, 2),             # 运维助手 → fast-search + sql-query
            (6, 8), (6, 5), (6, 1),     # 舆情分析 → image-vision（首个）+ kb-rag + fast-search
            (7, 1),                     # 数据脱敏 → fast-search
            (8, 4), (8, 2),             # 竞品监控 → chart-maker（首个）+ sql-query
        ]
        skill_bindings = [
            SkillBinding(agent_id=aid, skill_id=sid)
            for aid, sid in binding_data
        ]
        _idempotent_add_all(s, SkillBinding, skill_bindings)

        # ── resources ────────────────────────────────────────────
        resources = [
            ("kb", "产品手册 v2.1",  "PDF · 15页 · 更新于2026-07-20"),
            ("kb", "销售数据",      "Excel · 12MB · 更新于2026-07-22"),
            ("kb", "竞品分析报告",  "PDF · 8页 · 更新于2026-07-18"),
            ("ds", "2026年销售明细", "50万行 · 2026年度"),
            ("ds", "客户信息表",    "12万行 · 含联系方式"),
            ("ds", "产品库存数据",  "实时更新"),
            ("metric", "GMV 总成交额",  "环比 +12.5%"),
            ("metric", "转化率",       "3.8% · 较上月提升0.2%"),
            ("metric", "客单价",       "¥2,350 · 稳定"),
        ]
        resources = [
            Resource(id=i, type=typ, title=title, meta=meta)
            for i, (typ, title, meta) in enumerate([
                ("kb", "产品手册 v2.1",  "PDF · 15页 · 更新于2026-07-20"),
                ("kb", "销售数据",      "Excel · 12MB · 更新于2026-07-22"),
                ("kb", "竞品分析报告",  "PDF · 8页 · 更新于2026-07-18"),
                ("ds", "2026年销售明细", "50万行 · 2026年度"),
                ("ds", "客户信息表",    "12万行 · 含联系方式"),
                ("ds", "产品库存数据",  "实时更新"),
                ("metric", "GMV 总成交额",  "环比 +12.5%"),
                ("metric", "转化率",       "3.8% · 较上月提升0.2%"),
                ("metric", "客单价",       "¥2,350 · 稳定"),
            ], start=1)
        ]
        _idempotent_add_all(s, Resource, resources)

        # ── sessions（mock 历史会话）─────────────────────────────────
        session_data = [
            ("生成上周销售周报",   "销售分析", "completed", 1, "2026-07-22 14:30"),
            ("华东区域异常分析",   "销售分析", "completed", 1, "2026-07-22 10:15"),
            ("对比去年同比数据",   "财报解读", "completed", 1, "2026-07-21 16:45"),
            ("客服咨询-退货流程",  "客服助手", "pending",   2, "2026-07-21 09:20"),
            ("服务器日志排查",     "运维助手", "completed", 1, "2026-07-20 18:00"),
        ]
        sessions = [
            Session(
                id=f"sess-{i:04d}",
                title=title,
                agent_name=agent,
                status=status,
                user_id=user_id,
                created_at=_dt(ts),
                last_message_at=_dt(ts),
            )
            for i, (title, agent, status, user_id, ts) in enumerate(session_data, start=1)
        ]
        _idempotent_add_all(s, Session, sessions)

        # ── tasks ─────────────────────────────────────────────────
        task_data = [
            ("auto",   "每日销售日报",     "每天 09:00 自动生成",     "启用",     "每日 09:00"),
            ("auto",   "周度竞品分析",     "每周一 08:00 自动抓取",   "待执行",   "每周一 08:00"),
            ("auto",   "月度财报生成",     "每月1日 07:00 生成",      "已暂停",   "每月1日 07:00"),
            ("review", "新Agent发布审核",  "「竞品分析助手」v3.2 待审核", "待审核", "提交于 2026-07-22"),
            ("review", "数据脱敏申请",     "销售数据集申请脱敏处理",  "处理中",   "申请于 2026-07-21"),
            ("review", "技能上线审批",     "新技能「舆情分析」待审批", "待审核",   "提交于 2026-07-20"),
        ]
        tasks = [
            Task(
                id=i, type=typ, name=name, description=desc,
                status=status, schedule=sched,
            )
            for i, (typ, name, desc, status, sched) in enumerate(task_data, start=1)
        ]
        _idempotent_add_all(s, Task, tasks)

        # ── notifications ─────────────────────────────────────────
        notif_data = [
            ("销售周报生成完成",   "Agent 已生成本周销售周报，请前往产出物查看。",
                "10分钟前", False, "fa-check-circle",        "#10B981"),
            ("模型调用超时告警",   "Agent「客服助手」在 12:30 调用模型超时，请检查模型网关状态。",
                "1小时前",   False, "fa-exclamation-triangle", "#D97706"),
            ("新版本发布通知",     "Agent「竞品分析助手」v3.2 已成功发布，灰度比例 10%。",
                "昨天",      False, "fa-info-circle",         "#3B82F6"),
            ("系统升级完成",       "平台已升级至 v2.1，新增多Agent协作能力。",
                "2天前",     True,  "fa-check-circle",        "#10B981"),
        ]
        notifications = [
            Notification(
                id=i, title=title, description=desc, time_label=time_lbl,
                read=read, icon=icon, color=color,
            )
            for i, (title, desc, time_lbl, read, icon, color) in enumerate([
                ("销售周报生成完成",   "Agent 已生成本周销售周报，请前往产出物查看。",
                    "10分钟前", False, "fa-check-circle",        "#10B981"),
                ("模型调用超时告警",   "Agent「客服助手」在 12:30 调用模型超时，请检查模型网关状态。",
                    "1小时前",   False, "fa-exclamation-triangle", "#D97706"),
                ("新版本发布通知",     "Agent「竞品分析助手」v3.2 已成功发布，灰度比例 10%。",
                    "昨天",      False, "fa-info-circle",         "#3B82F6"),
                ("系统升级完成",       "平台已升级至 v2.1，新增多Agent协作能力。",
                    "2天前",     True,  "fa-check-circle",        "#10B981"),
            ], start=1)
        ]
        _idempotent_add_all(s, Notification, notifications)

        # ── triggers（真实 trigger 数据，替代 Notification 临时方案）───────────
        # 与 agent 联动：schedule 触发后调对应 agent 执行任务
        trigger_data = [
            # name, type, schedule, agent_id, enabled
            ("销售周报生成",   "schedule", "0 9 * * MON",    1, True),   # 每周一 09:00 → 销售分析
            ("月度财报推送",   "schedule", "0 8 1 * *",     2, True),   # 每月1日 08:00 → 财报解读
            ("每日销售日报",   "schedule", "0 18 * * *",    1, True),   # 每天 18:00 → 销售分析
            ("客服工单升级",   "event",    "ticket.escalated", 4, True),  # 事件触发 → 智能客服
            ("舆情风险预警",   "event",    "sentiment.negative", 6, True), # 情感负面事件 → 舆情分析
            ("竞品价格监控",   "schedule", "0 6 * * *",      8, False), # 每天 06:00 → 竞品监控（已暂停）
            ("周报自动起草",   "schedule", "0 17 * * FRI",   3, True),  # 每周五 17:00 → 周报生成
        ]
        triggers = [
            Trigger(
                id=i + 1,  # 从 2 开始（避开 notification 旧占位 id=1）
                name=name, type=typ, schedule=sched,
                agent_id=aid, enabled=en,
            )
            for i, (name, typ, sched, aid, en) in enumerate(trigger_data)
        ]
        _idempotent_add_all(s, Trigger, triggers)

        # ── artifacts ─────────────────────────────────────────────
        artifacts = [
            Artifact(
                id=i, title=title, type=typ, time_label=time_lbl,
                icon=icon, color=color,
            )
            for i, (title, typ, time_lbl, icon, color) in enumerate([
                ("华东区销售周报.pptx",   "文档", "2026-07-22 14:35", "fa-file-powerpoint", "#EF4444"),
                ("华南区销售周报.pdf",    "文档", "2026-07-22 14:36", "fa-file-pdf",        "#EF4444"),
                ("销售数据明细.xlsx",    "报表", "2026-07-22 14:40", "fa-file-excel",      "#16A34A"),
                ("月度看板报表",         "看板", "2026-07-21 17:00", "fa-chart-bar",       "#3B82F6"),
                ("竞品分析报告.docx",    "文档", "2026-07-20 11:20", "fa-file-word",       "#2563EB"),
            ], start=1)
        ]
        _idempotent_add_all(s, Artifact, artifacts)

        # ── llm_configs ───────────────────────────────────────────
        llm_configs = [
            LlmConfig(
                id=1,
                model_id="default",
                display_name="Default (env)",
                base_url="http://localhost:8000/v1",
                model_name="your-model-name",
                api_key="missing_or_placeholder",
                is_default=True,
            ),
            LlmConfig(
                id=2,
                model_id="deepseek-v4-flash",
                display_name="DeepSeek V4 Flash (thinking)",
                base_url="",
                model_name="deepseek-v4-flash",
                api_key="",
            ),
        ]
        _idempotent_add_all(s, LlmConfig, llm_configs)

        # ── token_usage(过去 30 天按天散落,撑起 DashboardToken 曲线)───────────
        import random
        rng = random.Random(42)
        agent_names = ["销售分析", "财报解读", "周报生成", "智能客服", "运维助手", "舆情分析"]
        providers = [("anthropic", "claude-3-5-sonnet"), ("openai", "gpt-4o-mini"),
                     ("deepseek", "deepseek-chat"), ("anthropic", "claude-3-haiku")]
        now = datetime.utcnow()
        rows = []
        for d in range(30):
            day = now - timedelta(days=29 - d)
            # 每天 5-20 次调用
            n = rng.randint(5, 20)
            for _ in range(n):
                prov, model = rng.choice(providers)
                prompt = rng.randint(200, 4000)
                completion = rng.randint(50, 1500)
                rows.append(TokenUsage(
                    conversation_id=f"sess-rng-{d}-{rng.randint(1000, 9999)}",
                    user_id=rng.choice([1, 2]),
                    tenant_id="default",
                    agent_name=rng.choice(agent_names),
                    provider=prov,
                    model=model,
                    prompt_tokens=prompt,
                    completion_tokens=completion,
                    total_tokens=prompt + completion,
                    cache_hit_tokens=int(prompt * rng.uniform(0, 0.4)) if rng.random() > 0.5 else 0,
                    cache_miss_tokens=0,
                    at=day.replace(
                        hour=rng.randint(8, 22), minute=rng.randint(0, 59),
                        second=rng.randint(0, 59), microsecond=0,
                    ),
                ))
        _idempotent_add_all(s, TokenUsage, rows)

        s.commit()


if __name__ == "__main__":
    import argparse
    import os
    import sys
    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    parser = argparse.ArgumentParser(description="Seed AgenticOrcha DB")
    parser.add_argument(
        "--target",
        choices=["auto", "sqlite", "pg"],
        default="auto",
        help="auto=按 DATABASE_URL 判定;sqlite/pg=强制路径",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="SQLite 路径下先清表再填(PG 路径忽略此 flag,PG 永远幂等)",
    )
    args = parser.parse_args()
    if args.target == "auto":
        target = "pg" if _is_pg() else "sqlite"
    else:
        target = args.target
    # PG 路径: 即使 --target=sqlite 也会被 _is_pg() 检查拦截,防止误清 PG 数据
    if target == "sqlite" and _is_pg():
        print("❌ DATABASE_URL 是 PG,但指定 --target=sqlite — 拒绝执行避免误清 PG")
        sys.exit(2)
    print(f"[db.seed] target={target} force={args.force}")
    seed_all(force=args.force)
    print(f"[db] Seed 完成: {get_database_url()}")
