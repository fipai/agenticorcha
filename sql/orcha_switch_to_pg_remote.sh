#!/usr/bin/env bash
# ECS 端:orcha-direct-llm 从 docker MySQL 切到 RDS PostgreSQL
# 2026-09-11
#
# 前置:RDS PG 上 chat_msg / chat_log 表已经建好(本会话从 Mac 端 PGPASSWORD=Popoman642142!
#       直接 psql ... -f orcha_create_tables_pg.sql 已执行,验证 SELECT 已成功)
#
# 这个脚本做的事:
#   1) 备份当前 /opt/orcha/.env.dev
#   2) 把 .env.dev 里 db.* 改成 PG(RDS)
#   3) 备份当前 db_message_store.py
#   4) 拉新版本 db_message_store.py(Mac 这边写好的 ON CONFLICT 版本)
#   5) 重启 orcha-direct-llm
#   6) 看启动日志确认连 PG 成功
#
# 回滚:
#   cp /opt/orcha/backup/db-perf-<时间戳>/.env.dev /opt/orcha/.env.dev
#   cp /opt/orcha/backup/db-perf-<时间戳>/db_message_store.py /opt/orcha/workflow/direct_llm/store/
#   sudo systemctl restart 'orcha-direct-llm@*'

set -euo pipefail

TARBALL_URL="${1:-}"
if [[ -z "$TARBALL_URL" ]]; then
    echo "用法: bash orcha_switch_to_pg_remote.sh <tarball_url>"
    echo "示例:"
    echo "  bash orcha_switch_to_pg_remote.sh https://workout-unity-permissions-ctrl.trycloudflare.com/orcha-db-perf-pg.tar.gz"
    exit 1
fi

ENV_FILE=/opt/orcha/.env.dev
BACKUP_DIR=/opt/orcha/backup/db-perf-pg-$(date +%Y%m%d-%H%M%S)
mkdir -p "$BACKUP_DIR"

echo "==> 0) 备份当前 .env.dev 和 db_message_store.py"
cp "$ENV_FILE" "$BACKUP_DIR/.env.dev.bak"
cp /opt/orcha/workflow/direct_llm/store/db_message_store.py "$BACKUP_DIR/db_message_store.py.bak"
echo "    备份目录: $BACKUP_DIR"

echo "==> 1) 下载 Mac 端打包的 db_message_store.py 改动"
cd /tmp
wget -q "$TARBALL_URL" -O orcha-db-perf-pg.tar.gz
ls -la orcha-db-perf-pg.tar.gz

echo "==> 2) 解压覆盖 db_message_store.py"
cd /opt/orcha
tar -xzf /tmp/orcha-db-perf-pg.tar.gz
ls -la workflow/direct_llm/store/db_message_store.py

echo "==> 3) 验证改动:ON CONFLICT 语法是否落地"
grep -c "on_conflict_do_update" workflow/direct_llm/store/db_message_store.py && echo "    ✓ PG upsert 已就位" || (echo "    ✗ db_message_store.py 未改对!" && exit 1)

echo "==> 4) 备份现有 .env.dev 后改 db.* 为 PG 配置"
echo "    当前 db. 配置:"
grep '^db\.' "$ENV_FILE" || echo "    (没找到 db.* 配置)"

# 改 5 个 db. 配置项 (sed -i 替换已存在的,没有则追加)
sed -i.bak \
    -e 's|^db\.driver=.*|db.driver=postgresql+asyncpg|' \
    -e 's|^db\.host=.*|db.driver-host-marker|; s|^db\.driver-host-marker=.*|db.host=pgm-2ze834z5bs28y31fvo.pg.rds.aliyuncs.com|' \
    -e 's|^db\.port=.*|db.port=5432|' \
    -e 's|^db\.database=.*|db.database=datacognis|' \
    -e 's|^db\.user=.*|db.user=fipai|' \
    "$ENV_FILE"

# 密码:删旧 db.password=, 追加新
sed -i '/^db\.password=/d' "$ENV_FILE"
echo 'db.password=Popoman642142!' >> "$ENV_FILE"

echo "    改完后的 db. 配置:"
grep '^db\.' "$ENV_FILE"

echo "==> 5) 验证 asyncpg 已装"
/opt/orcha/.venv311/bin/python -c "import asyncpg; print('asyncpg', asyncpg.__version__)" || (
    echo "    ❌ asyncpg 没装,先: /opt/orcha/.venv311/bin/pip install asyncpg"
    exit 1
)

echo "==> 6) 重启 orcha-direct-llm (4 个 uvicorn)"
sudo systemctl restart 'orcha-direct-llm@*'
sleep 4
sudo systemctl status 'orcha-direct-llm@*' --no-pager --no-block | head -25 || true

echo "==> 7) 验证:看启动日志连的是 PG 不是 MySQL"
journalctl -u 'orcha-direct-llm@1' -n 80 --no-pager | grep -iE 'postgres|asyncpg|sqlalchemy|database|error' | head -20

echo
echo "==> 8) 端到端:浏览器开 orcha.fipai.cn 发条消息,然后回 RDS 查 chat_log 应该多一行"
echo "    PGPASSWORD=Popoman642142! psql -h pgm-2ze834z5bs28y31fvo.pg.rds.aliyuncs.com -U fipai -d datacognis -c 'SELECT COUNT(*) FROM chat_log;'"
echo
echo "==> 全部完成 ✅"
echo "    回滚命令:"
echo "      cp $BACKUP_DIR/.env.dev.bak $ENV_FILE"
echo "      cp $BACKUP_DIR/db_message_store.py.bak /opt/orcha/workflow/direct_llm/store/db_message_store.py"
echo "      sudo systemctl restart 'orcha-direct-llm@*'"
