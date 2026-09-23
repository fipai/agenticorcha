#!/bin/bash
#
# repair-sqlite-dbs.sh — 修复损坏的 sqlite checkpoint DB
#
# 场景:
#   /opt/orcha/agent/data/dify_checkpoints.db 变成 0 字节 (损坏)
#   → gateway 启动时报 "attempt to write a readonly database" / "file is not a database"
#   → Dify router 挂掉, /api/v1/dify/chat 静默失败
#
# 根因 (M6.6 排查):
#   - 0 字节文件通常是被 systemd ProtectSystem=strict 保护时, 进程 SIGKILL 留下的
#     半写入状态, 或者 audit agent 误清理
#   - sqlite 不容忍 0 字节文件, 会拒绝打开
#
# 用法:
#   ssh ecs
#   sudo /opt/orcha/deploy/systemd/repair-sqlite-dbs.sh
#   systemctl restart orcha-gateway.service orcha-direct-llm.service
#   journalctl -u orcha-gateway --since "1 minute ago" | grep -i dify
#
# 警告:
#   - 会删除 dify_checkpoints.db + agent_checkpoints.db 的现有内容
#   - 这意味着 Dify / agent 的 session 历史会丢失
#   - 如果 DB 是好的 (size > 0), 脚本会跳过, 不动它

set -e

DATA_DIR="/opt/orcha/agent/data"
BACKUP_DIR="/opt/orcha/agent/data.bak-$(date +%Y%m%d-%H%M%S)"

if [ ! -d "$DATA_DIR" ]; then
  echo "❌ $DATA_DIR 不存在, 跳过"
  exit 0
fi

cd "$DATA_DIR"
echo "🔍 检查 $DATA_DIR ..."

# 需要修复的 db 列表
DBS=( "dify_checkpoints.db" "agent_checkpoints.db" )

REPAIRED=0
for db in "${DBS[@]}"; do
  if [ ! -f "$db" ]; then
    echo "  $db: 不存在, 跳过 (服务启动时会自动创建)"
    continue
  fi

  SIZE=$(stat -c%s "$db" 2>/dev/null || stat -f%z "$db")
  if [ "$SIZE" -gt 0 ]; then
    # 大小正常, 用 sqlite3 验证 header
    if command -v sqlite3 >/dev/null 2>&1; then
      if sqlite3 "$db" "PRAGMA integrity_check;" >/dev/null 2>&1; then
        echo "  $db: $SIZE bytes, integrity OK, 跳过"
        continue
      else
        echo "  ⚠️  $db: $SIZE bytes 但 integrity_check 失败 (header 损坏)"
      fi
    else
      echo "  ✓  $db: $SIZE bytes (无 sqlite3 命令, 假设 OK; 启动失败再回来)"
      continue
    fi
  else
    echo "  ⚠️  $db: 0 字节 (空文件, sqlite 不能打开)"
  fi

  # 需要修复: 备份 + 删除
  if [ "$REPAIRED" -eq 0 ]; then
    mkdir -p "$BACKUP_DIR"
    echo "📦 备份到 $BACKUP_DIR"
  fi
  mv "$db" "$BACKUP_DIR/"
  echo "  🗑️  删 $db (服务启动时重建空 DB)"
  REPAIRED=$((REPAIRED + 1))
done

# workspace 子目录 (Dify session 文件)
if [ -d "workspace" ]; then
  echo "  ✓ workspace/: 存在 (Dify session files, 不动)"
fi

if [ "$REPAIRED" -gt 0 ]; then
  echo
  echo "✅ 修复完成 ($REPAIRED 个 DB 重建)"
  echo "   旧 DB 在: $BACKUP_DIR"
  echo "   下一步: 重启 gateway 让它重建 schema:"
  echo "     systemctl restart orcha-gateway.service"
  echo "     journalctl -u orcha-gateway --since '1 minute ago' | grep -iE 'dify|sqlite'"
else
  echo "✅ 没有需要修复的 DB"
fi