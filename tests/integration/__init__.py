"""P2-C.2 — Python PG 集成测试。

跑法：
    .venv311/bin/python tests/integration/test_pg_migrations.py
    .venv311/bin/python tests/integration/test_pg_models.py

依赖：testcontainers>=4.10 + docker daemon（无 docker 会自动 skip + warning）
每个测试独立启停 PG 容器（约 10s/case），全套约 60-90s。
"""