#!/usr/bin/env bash
# backup-data.sh — ECS 数据定期备份 (SQLite + checkpoint + releases manifest)
#
# 设计:
#   /opt/orcha/backups/
#     ├── dev.db.<UTC-timestamp>.gz
#     ├── agent_checkpoints.db.<UTC-timestamp>.gz
#     ├── dify_checkpoints.db.<UTC-timestamp>.gz
#     └── manifest.<UTC-timestamp>.json    (releases/ 现状)
#
# 默认 keep_last=7 (一周). 老的 tar.gz 自动 prune.
#
# 用法 (root 或 sudo):
#   sudo bash deploy/backup-data.sh             # 默认 keep 7
#   sudo bash deploy/backup-data.sh --keep 30   # keep 30 天
#
# 定时 (systemd timer):
#   /etc/systemd/system/orcha-backup.{service,timer} — 每日 03:30 跑一次

set -euo pipefail

ORCHA_ROOT="${ORCHA_ROOT:-/opt/orcha}"
BACKUP_DIR="$ORCHA_ROOT/backups"
KEEP_LAST=7
[ "${1:-}" = "--keep" ] && KEEP_LAST="${2:-7}"

mkdir -p "$BACKUP_DIR"
TS="$(date -u +%Y%m%dT%H%M%SZ)"

# ── 1. SQLite DBs (dev.db 是热库, 必须 -backup 不锁写) ──
echo "→ backup SQLite → $BACKUP_DIR"
for db in dev.db agent_checkpoints.db dify_checkpoints.db; do
  src="$ORCHA_ROOT/data/$db"
  [ -f "$src" ] || continue
  tmp="$(mktemp -t "${db}.gz.XXXXXX")"
  # sqlite3 .backup 是 atomic snapshot; 走 python -c 走 .backup 命令避免加 sqlite3 cli
  PYTHON_BIN="${PYTHON_BIN:-$ORCHA_ROOT/.venv311/bin/python}"
  [ -x "$PYTHON_BIN" ] || PYTHON_BIN="$(command -v python3)"
  "$PYTHON_BIN" - <<PY "$src" "$tmp"
import sqlite3, gzip, sys
src, dst = sys.argv[1], sys.argv[2]
con = sqlite3.connect(f"file:{src}?mode=ro", uri=True)
with con:
    backup_con = sqlite3.connect(":memory:")
    con.backup(backup_con)
with gzip.open(dst, "wb", compresslevel=6) as f:
    f.write("\n".join(backup_con.iterdump()).encode("utf-8"))
con.close()
backup_con.close()
PY
  mv "$tmp" "$BACKUP_DIR/${db}.${TS}.gz"
  # 完整性校验: gunzip -t 只解 header/crc 不写真文件, 损坏时非 0 退出
  # 走 set -e 直接 fail, systemd timer 状态 failed → 告警链路触发
  if ! gunzip -t "$BACKUP_DIR/${db}.${TS}.gz" 2>/dev/null; then
    echo "❌ $db backup 损坏 (gunzip -t 失败): $BACKUP_DIR/${db}.${TS}.gz" >&2
    rm -f "$BACKUP_DIR/${db}.${TS}.gz"
    exit 1
  fi
  echo "   ✓ ${db}.${TS}.gz ($(du -h "$BACKUP_DIR/${db}.${TS}.gz" | cut -f1))  [integrity ok]"
done

# ── 2. Manifest: 哪些 release 在跑 / 哪些是 .prev ──
echo "→ manifest → $BACKUP_DIR/manifest.${TS}.json"
ORCHA_ROOT="$ORCHA_ROOT" python3 - <<PY > "$BACKUP_DIR/manifest.${TS}.json"
import json, os, hashlib
root = os.environ["ORCHA_ROOT"]
out = {
    "ts": "${TS}",
    "orcha_root": root,
    "current": os.path.realpath(f"{root}/current") if os.path.exists(f"{root}/current") else None,
    "releases": [],
}
rel_dir = f"{root}/releases"
if os.path.isdir(rel_dir):
    for entry in sorted(os.listdir(rel_dir)):
        p = f"{rel_dir}/{entry}"
        if os.path.isdir(p):
            ver_file = f"{p}/VERSION"
            # recursive byte size, follow symlinks=False to avoid dup-counting
            total = 0
            for dirpath, _dirs, files in os.walk(p, followlinks=False):
                for f in files:
                    try:
                        total += os.path.getsize(os.path.join(dirpath, f))
                    except OSError:
                        pass
            out["releases"].append({
                "ver": entry,
                "version": open(ver_file).read().strip() if os.path.exists(ver_file) else None,
                "size_kb": total // 1024,
            })
print(json.dumps(out, indent=2, ensure_ascii=False))
PY

# ── 3. Prune: 留最近 N 份 ──
# 注意: 不能用 set -e + `ls | tail | while read` 这条 pipe, tail 关闭 stdin
# 时会 SIGPIPE (exit 141), pipefail 把它带上 -> set -e 直接 exit 2,
# 实际上 prune 已经完成. 局部 set +e + 把 pruned 写文件避免 subshell 丢失.
echo "→ prune 旧备份 (keep last $KEEP_LAST)"
pruned_file="$(mktemp -t orcha-pruned.XXXXXX)"
echo 0 > "$pruned_file"
set +e
for f in "$BACKUP_DIR"/*.gz "$BACKUP_DIR"/manifest.*.json; do
  [ -f "$f" ] || continue
  base="$(basename "$f")"
  # 名字 = <db>.<TS>.gz, 剥掉最后 .gz 再剥掉最后 .<TS> 得 db_part
  # 例: agent_checkpoints.db.20260929T075447Z.gz -> agent_checkpoints.db
  no_gz="${base%.gz}"
  db_part="${no_gz%.*}"
  count=$(ls -1 "$BACKUP_DIR/$db_part".*.gz "$BACKUP_DIR/$db_part".*.json 2>/dev/null | wc -l)
  if [ "$count" -gt "$KEEP_LAST" ]; then
    while IFS= read -r old; do
      [ -n "$old" ] || continue
      rm -f "$old"
      n=$(cat "$pruned_file")
      echo $((n + 1)) > "$pruned_file"
    done < <(ls -1t "$BACKUP_DIR/$db_part".*.gz "$BACKUP_DIR/$db_part".*.json 2>/dev/null | tail -n +$((KEEP_LAST + 1)))
  fi
done
set -e
pruned=$(cat "$pruned_file")
rm -f "$pruned_file"
echo "   pruned $pruned"

# ── 4. 总览 ──
echo
echo "=== 当前备份 ($BACKUP_DIR) ==="
ls -lh "$BACKUP_DIR" | tail -n +2  # 去掉 . .. 行
df -h "$BACKUP_DIR" | tail -2
echo
echo "✅ Backup done → $BACKUP_DIR (keep=$KEEP_LAST)"
