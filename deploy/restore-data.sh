#!/usr/bin/env bash
# restore-data.sh — Restore SQLite DBs from backup-data.sh output.
#
# /opt/orcha/backups/
#   dev.db.<UTC-timestamp>.gz
#   agent_checkpoints.db.<UTC-timestamp>.gz
#   dify_checkpoints.db.<UTC-timestamp>.gz
#
# Backup 格式 = sqlite3 .iterdump() 输出 (纯 SQL) gzip 压缩. Restore 反向:
#   gunzip → executescript() 写到 target.
#
# ECS 没装 sqlite3 CLI, 全部走 $ORCHA_ROOT/.venv311/bin/python (snapshot 同).
#
# 用法 (root):
#   sudo bash deploy/restore-data.sh --list                                # 列可用备份
#   sudo bash deploy/restore-data.sh dev.db --latest                       # 最新一份
#   sudo bash deploy/restore-data.sh dev.db --ts 20260929T075447Z          # 指定 TS
#   sudo bash deploy/restore-data.sh all --latest                          # 三个 DB 一起还原
#   sudo bash deploy/restore-data.sh dev.db --latest --yes                 # 跳过交互确认
#
# Safety:
#   - 自动 snapshot 当前 DB → <db>.pre-restore.<TS>.gz (覆盖前)
#   - 停 orcha-gateway + orcha-direct-llm 释放 SQLite lock; EXIT trap 重启
#   - 还原后 PRAGMA integrity_check, 非 ok 直接 exit 1
#   - target 路径硬限 /opt/orcha/data/ 下 (防误传写到其他路径)
#   - WAL/SHM 兄弟文件先 rm (避免 import 时撞 stale lock)

set -euo pipefail

ORCHA_ROOT="${ORCHA_ROOT:-/opt/orcha}"
BACKUP_DIR="$ORCHA_ROOT/backups"
DATA_DIR="$ORCHA_ROOT/data"
PYTHON_BIN="${PYTHON_BIN:-$ORCHA_ROOT/.venv311/bin/python}"
[ -x "$PYTHON_BIN" ] || PYTHON_BIN="$(command -v python3)"

SUPPORTED_DBS=(dev.db agent_checkpoints.db dify_checkpoints.db)

DB_NAME=""
TS_ARG=""
LIST_ONLY=0
ASSUME_YES=0

usage() {
  sed -n '2,22p' "$0"
}

while [ $# -gt 0 ]; do
  case "$1" in
    --list|-l)   LIST_ONLY=1 ;;
    --latest)    TS_ARG="--latest" ;;
    --ts)        TS_ARG="${2:-}"; shift ;;
    --yes|-y)    ASSUME_YES=1 ;;
    --help|-h)   usage; exit 0 ;;
    dev.db|agent_checkpoints.db|dify_checkpoints.db|all) DB_NAME="$1" ;;
    *) echo "❌ 未知参数: $1" >&2; usage; exit 1 ;;
  esac
  shift
done

# ── List mode (不需要 root, 纯只读) ──
if [ "$LIST_ONLY" = "1" ]; then
  echo "=== $BACKUP_DIR 可用备份 (每个 DB 最多 10 条, 最新优先) ==="
  for db in "${SUPPORTED_DBS[@]}"; do
    echo "── $db ──"
    found=0
    while IFS= read -r f; do
      [ -z "$f" ] && continue
      ts="$(basename "$f" .gz | awk -F. '{print $NF}')"
      sz="$(du -h "$f" | cut -f1)"
      printf '  %s  %6s  %s\n' "$ts" "$sz" "$f"
      found=1
    done < <(ls -1t "$BACKUP_DIR/${db}."*.gz 2>/dev/null | head -10)
    [ "$found" = "0" ] && echo "  (none)"
  done
  exit 0
fi

# ── Resolve TS (输出 TS 字符串到 stdout) ──
resolve_ts() {
  local db="$1" want="$2"
  # 排除 pre-restore 文件: restore 前的自动 snapshot, 形如 <db>.pre-restore.<TS>.gz,
  # 不是真正的 backup, 不能被 --latest 选到 (会覆盖真正的当前 backup).
  if [ "$want" = "--latest" ] || [ -z "$want" ]; then
    local latest
    latest="$(ls -1t "$BACKUP_DIR/${db}."*.gz 2>/dev/null | grep -v 'pre-restore' | head -1)"
    [ -z "$latest" ] && { echo "❌ $db 没有备份" >&2; return 1; }
    basename "$latest" .gz | awk -F. '{print $NF}'
  else
    if ! compgen -G "$BACKUP_DIR/${db}.${want}.gz" > /dev/null; then
      echo "❌ $db 没有 TS=$want 的备份" >&2
      return 1
    fi
    echo "$want"
  fi
}

# ── Pre-flight ──
[ "$(id -u)" = "0" ] || { echo "❌ 必须 root" >&2; exit 1; }
[ -n "$DB_NAME" ] || { echo "❌ 必须指定 dev.db | agent_checkpoints.db | dify_checkpoints.db | all" >&2; usage; exit 1; }

# 预解析, 让用户看到准确的还原源
declare -A RESOLVED=()
if [ "$DB_NAME" = "all" ]; then
  for db in "${SUPPORTED_DBS[@]}"; do
    ts="$(resolve_ts "$db" "${TS_ARG:---latest}" 2>/dev/null)" || { echo "❌ $db 解析 TS 失败"; exit 1; }
    RESOLVED[$db]="$ts"
  done
else
  ts="$(resolve_ts "$DB_NAME" "${TS_ARG:---latest}" 2>/dev/null)" || exit 1
  RESOLVED[$DB_NAME]="$ts"
fi

if [ "$ASSUME_YES" != "1" ]; then
  echo "即将还原:"
  for db in "${!RESOLVED[@]}"; do
    echo "  • $db ← ${db}.${RESOLVED[$db]}.gz"
  done
  echo
  echo "操作:"
  echo "  1) snapshot 当前 DB → $BACKUP_DIR/<db>.pre-restore.<TS>.gz"
  echo "  2) 停 orcha-gateway + orcha-direct-llm"
  echo "  3) 还原 + PRAGMA integrity_check"
  echo "  4) EXIT 时起回被停的服务"
  read -rp "确认? 输入 yes 继续: " ans
  [ "$ans" = "yes" ] || { echo "已取消"; exit 0; }
fi

# ── 停服务 (EXIT trap 重启) ──
STOPPED=()
cleanup() {
  local ec=$?
  for s in "${STOPPED[@]}"; do
    echo "→ start $s"
    systemctl start "$s" 2>/dev/null || true
  done
  exit "$ec"
}
trap cleanup EXIT INT TERM

stop_svc() {
  if systemctl is-active --quiet "$1" 2>/dev/null; then
    echo "→ stop $1"
    systemctl stop "$1"
    STOPPED+=("$1")
  fi
}
stop_svc orcha-gateway
stop_svc orcha-direct-llm

# ── Snapshot 当前 (用 Python .backup API + iterdump, 跟 backup-data.sh 对称) ──
snapshot_db() {
  local target="$1" pre_gz="$2"
  "$PYTHON_BIN" - "$target" "$pre_gz" <<'PY'
import sqlite3, gzip, sys
src, dst = sys.argv[1], sys.argv[2]
con = sqlite3.connect(f"file:{src}?mode=ro", uri=True)
with con:
    bc = sqlite3.connect(":memory:")
    con.backup(bc)
with gzip.open(dst, "wb", compresslevel=6) as f:
    f.write("\n".join(bc.iterdump()).encode("utf-8"))
PY
}

# ── 还原一个 DB ──
restore_one() {
  local db="$1"
  local ts="${RESOLVED[$db]}"
  local src="$BACKUP_DIR/${db}.${ts}.gz"
  local target="$DATA_DIR/$db"

  # 安全: target 必须在 DATA_DIR 下
  case "$target" in
    "$DATA_DIR"/*) ;;
    *) echo "❌ 拒绝写到 $target (不在 $DATA_DIR)" >&2; return 1 ;;
  esac

  mkdir -p "$DATA_DIR"

  # snapshot 当前
  local pre_ts
  pre_ts="$(date -u +%Y%m%dT%H%M%SZ)"
  if [ -f "$target" ]; then
    echo "→ snapshot current $db → $BACKUP_DIR/${db}.pre-restore.${pre_ts}.gz"
    snapshot_db "$target" "$BACKUP_DIR/${db}.pre-restore.${pre_ts}.gz"
  fi

  # 还原: gunzip → executescript
  # iterdump 是 CREATE TABLE ... INSERT ..., 必须在空 DB 上跑; 先删 target
  # + WAL/SHM 兄弟, 避免 stale lock + 表已存在错误
  echo "→ restore $db ← $src"
  rm -f "$target" "$target-wal" "$target-shm"
  if ! "$PYTHON_BIN" - "$src" "$target" <<'PY'
import gzip, sqlite3, sys
src, dst = sys.argv[1], sys.argv[2]
sql = gzip.open(src, "rt", encoding="utf-8").read()
con = sqlite3.connect(dst)
with con:
    con.executescript(sql)
con.close()
PY
  then
    echo "❌ restore failed for $db (Python subprocess 非 0 退出)" >&2
    return 1
  fi
  [ -f "$target" ] || { echo "❌ restore 后 $target 不存在" >&2; return 1; }

  # integrity check
  local integ
  integ="$("$PYTHON_BIN" - "$target" <<'PY'
import sqlite3, sys
con = sqlite3.connect(sys.argv[1])
row = con.execute("PRAGMA integrity_check").fetchone()
print(row[0] if row else "empty")
PY
)"
  if [ "$integ" != "ok" ]; then
    echo "❌ integrity_check 失败: $integ" >&2
    return 1
  fi
  echo "   ✓ $db integrity ok ($(du -h "$target" | cut -f1))"
}

# ── run ──
ec=0
if [ "$DB_NAME" = "all" ]; then
  for db in "${SUPPORTED_DBS[@]}"; do
    restore_one "$db" || { ec=1; break; }
  done
else
  restore_one "$DB_NAME" || ec=1
fi

if [ "$ec" = "0" ]; then
  echo
  echo "✅ Restore done. Services will be restarted on EXIT."
fi
exit "$ec"
