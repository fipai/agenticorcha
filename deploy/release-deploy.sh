#!/usr/bin/env bash
# release-deploy.sh — 在 ECS 上把 release tar.gz 部署为"current" 版本.
#
# 设计:
#   /opt/orcha/
#   ├── releases/<ver>/              本次要部署的 release 内容 (解压到这里)
#   ├── releases/<ver>.prev          上一个版本(rollback 切这个)
#   └── current -> releases/<ver>    当前激活 (symlink)
#
#   /opt/console/agenticorcha-console-web.jar -> /opt/orcha/current/console/...
#   /var/www/orcha/dist             -> /opt/orcha/current/orcha/dist
#   /var/www/console/dist           -> /opt/orcha/current/console/dist
#   /etc/systemd/system/{orcha-gateway,direct-llm,fipai-console}.service
#                                    **实体文件**, 来自 deploy/systemd/, 不跟 release 走
#
# 用法 (root 或 sudo):
#   sudo bash release-deploy.sh /tmp/release-2026-09-28-abc123.tar.gz
#   sudo bash release-deploy.sh /tmp/release-2026-09-28-abc123.tar.gz --skip-restart   # 只切 symlink 不重启
#
# 回滚:
#   sudo bash release-rollback.sh

set -euo pipefail

TAR="${1:?usage: $0 <release.tar.gz> [--skip-restart]}"
SKIP_RESTART=0
[ "${2:-}" = "--skip-restart" ] && SKIP_RESTART=1

ORCHA_ROOT=/opt/orcha
RELEASES_DIR="$ORCHA_ROOT/releases"
CURRENT_LINK="$ORCHA_ROOT/current"

# systemd unit 的 source of truth 是**部署目录** (deploy/), 不是 release。
# 仓库 02AgenticOrcha/deploy/systemd/ → 服务器 /opt/orcha/deploy/systemd/
DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
UNIT_SRC="$DEPLOY_DIR/systemd"
UNITS="orcha-gateway.service orcha-direct-llm.service fipai-console.service"

# 等一个 URL 变成就绪状态。
# 旧版脚本 systemctl restart 完**立刻 curl**, JVM 那时还没起来 (~25s),
# 拿到 502 就被当成「部署失败」—— 实际上只是启动延迟(第 7 轮量过)。
# 这里轮询到期望状态为止, 超时才报。
wait_http() {
  local url="$1" label="$2" want="${3:-200}" max="${4:-90}" i=0 code=""
  while [ "$i" -lt "$max" ]; do
    i=$((i + 1))
    code="$(curl -sk -o /dev/null -w '%{http_code}' --max-time 5 "$url" || echo 000)"
    if [ "$want" = "200" ]; then
      if [ "$code" = "200" ]; then echo "   $label ready: HTTP $code (${i}s)"; return 0; fi
    else
      case "$code" in
        502|503|504|000) ;;
        *) echo "   $label ready: HTTP $code (${i}s)"; return 0 ;;
      esac
    fi
    sleep 2
  done
  echo "   ⚠️  $label ${max}s 内没就绪 (最后 HTTP $code)" >&2
  return 1
}

# ── 1. 前置检查 ───────────────────────────────────────────
[ "$(id -u)" = "0" ] || { echo "❌ 必须 root" >&2; exit 1; }
[ -f "$TAR" ] || { echo "❌ tar.gz 不存在: $TAR" >&2; exit 1; }

VER="$(basename "$TAR" .tar.gz | sed 's/^release-//')"
DEST="$RELEASES_DIR/$VER"

if [ -d "$DEST" ]; then
  echo "❌ $DEST 已存在 (避免覆盖), 改版本号或 rm 后重试" >&2
  exit 1
fi

mkdir -p "$RELEASES_DIR"

# ── 2. 解压 release ──────────────────────────────────────
# 防呆: 先看 tar 顶层目录名, 必须 == $VER, 否则是 stale tar (老 build 输出
# release-X/ 顶层), 拒绝 — 避免在 releases/ 下留一个 release-X/ 的 stale 目录
# (历史教训: 2026-09-28 部署时有人手动解 tar 留了 release-2026-09-28-p2/,
# current symlink 没问题, 但多占 177M 盘 + manifest 永远报两条 release).
TOP_IN_TAR="$(tar -tzf "$TAR" 2>/dev/null | awk -F/ '{print $1}' | sort -u | head -1)"
if [ -n "$TOP_IN_TAR" ] && [ "$TOP_IN_TAR" != "$VER" ]; then
  echo "❌ tar 顶层目录 [$TOP_IN_TAR] != VER [$VER], 拒绝 (老 build 脚本输出 release-X/, 防 stale)" >&2
  echo "   应来自 build-release.sh, 顶层目录 == VER" >&2
  exit 1
fi

echo "→ 解压 $TAR → $DEST"
tar -xzf "$TAR" -C "$RELEASES_DIR"

# 二次校验: 解压后 $DEST 必须存在 (tar 顶层对但意外没解压出来)
if [ ! -d "$DEST" ]; then
  echo "❌ 解压后 $DEST 不存在, tar 内容跟预期不符" >&2
  echo "   当前 $RELEASES_DIR 内容: $(ls -1 "$RELEASES_DIR")" >&2
  exit 1
fi

# 校验 SHA256SUMS
#   **按输出内容判断, 不依赖退出码** ——
#   旧写法 `( … | grep … | grep -v 'OK$' ) && { 拒绝 } || true` 在 set -euo pipefail 下
#   **两个方向都进不了 && 分支**:
#     · 全部 OK 时, 最后一个 grep 无匹配退出 1 ⇒ 管道非 0;
#     · 有文件损坏时, sha256sum -c 退出 1 ⇒ pipefail 取最右非零 ⇒ 管道仍非 0。
#   ⇒ 那道「❌ checksum 失败」分支**在任何情况下都不可达**, 坏包照样被装成 current。
#   (2026-11-14 审计发现: 这道闸门从上线到现在**一次都没生效过**。)
#   现在改成: 拿全部输出, 任何**不是 OK** 的行都算失败。
#   排除两类不算失败的行:
#     ① `./SHA256SUMS: FAILED` —— 存量 release 的清单含**自引用行**(旧 build 脚本
#        用 `> SHA256SUMS` 重定向, shell 先创建目标文件, find 再把它算进清单),
#        那一行永远 FAILED。不排除 ⇒ 存量 release 全被拒 ⇒ **回滚路径直接断掉**。
#     ② `sha256sum: WARNING: …` —— sha256sum 对上面那个自引用行打的汇总警告。
echo "→ 校验 SHA256SUMS"
if [ ! -f "$DEST/SHA256SUMS" ]; then
  echo "❌ release 里没有 SHA256SUMS, 拒绝部署 (无法校验完整性)" >&2
  rm -rf "$DEST"; exit 1
fi
if [ ! -s "$DEST/SHA256SUMS" ]; then
  echo "❌ SHA256SUMS 是空文件, 拒绝部署 (等于没校验)" >&2
  rm -rf "$DEST"; exit 1
fi
CHECK_OUT="$( cd "$DEST" && sha256sum -c SHA256SUMS 2>&1 || true )"
BAD="$(printf '%s\n' "$CHECK_OUT" \
        | grep -vE '^$' \
        | grep -vE ': OK$' \
        | grep -vE '(^|/)SHA256SUMS: FAILED$' \
        | grep -vE '^sha256sum: WARNING:' \
        || true)"
if [ -n "$BAD" ]; then
  echo "❌ checksum 失败, 拒绝部署:" >&2
  printf '%s\n' "$BAD" | sed 's/^/   /' >&2
  rm -rf "$DEST"; exit 1
fi
echo "   ✓ 校验通过"

# ── 3. 记下旧版本 (rollback 用) ──────────────────────────
# .prev 必须是**软链**:release-rollback.sh 用 basename(readlink -f .prev) 取版本号,
# 旧版这里造的是目录副本 → basename 得到 ".prev" → 回滚把 current 指向不存在的
# releases/.prev,3 个 unit 全挂。这条路径在 2026-11-08 才第一次被真正走通。
# 软链形态下旧 release 目录万一被 GC 掉,release-rollback.sh 的存在性检查会
# 明确报错退出,而不是把 current 指向空。
if [ -L "$CURRENT_LINK" ]; then
  OLD_VER="$(readlink "$CURRENT_LINK" | sed 's|^releases/||')"
  if [ "$OLD_VER" = "$VER" ]; then
    # 同名重装: 有人手工 rm -rf 掉 current 指向的目录, 再部署同一个版本。
    # 此时 OLD_VER == VER, 而 $RELEASES_DIR/$OLD_VER **就是刚解压出来的这份** ——
    # 旧写法会拿它当「上一版」, 于是 .prev → 自己 ⇒ 回滚是原地踏步。
    # 判重必须排在 [ -d ] 检查**之前**: .prev 保持原样(它指的仍是真正的上一版)。
    echo "   ⚠️ 当前 current 就是 $VER (同名重装), 保持 .prev 不变"
  elif [ -d "$RELEASES_DIR/$OLD_VER" ]; then
    rm -rf "$ORCHA_ROOT/.prev"
    ln -sfn "releases/$OLD_VER" "$ORCHA_ROOT/.prev"
    echo "   (rollback target = releases/$OLD_VER)"
  else
    echo "   ⚠️ 旧 current 指向的 $RELEASES_DIR/$OLD_VER 不存在, 跳过 .prev 创建"
  fi
else
  rm -rf "$ORCHA_ROOT/.prev"
  echo "   (current 不是软链, 清掉 .prev)"
fi

# ── 4. 装 systemd unit (必须在切 current 之前) ─────────────
# systemd unit: 部署单元, **不跟 release 走**
# 以前这里是 `ln -sfn "$CURRENT_LINK/systemd/$u.service" /etc/systemd/system/...`
# —— unit 的版本跟着 release 走。两个后果都是实测出来的:
#   ① 回滚会把旧 release 里的旧 unit 一起装回去 → 第 7 轮修好的自愈参数
#      (KillSignal=SIGTERM / SuccessExitStatus=143 / StartLimitIntervalSec)
#      被原样装回,「崩 5 次就永久死亡」「JVM 停不下来」的老毛病复活;
#   ② release 里那份 unit 可能比仓库旧 —— 2026-11-08 实测线上的
#      orcha-direct-llm.service 就停在修复前的老形态(ExecStop + SIGQUIT),
#      而仓库里那份早已修好, **修好的修复根本没上线**。
# 现在 unit 装成**实体文件**, 源是部署目录 deploy/systemd/(仓库是 source of truth),
# 回滚脚本完全不碰它。
#
# 顺序有讲究: 旧 unit 是指向 current/systemd/ 的软链, current 一翻转它就断了 ——
# 「变更前的 md5」就量不到, 只能显示成 none(2026-11-09 在 DecisionOps 上踩到)。
# 所以装 unit 放在翻转 current **之前**。
UNIT_CHANGED=0
for u in $UNITS; do
  src="$UNIT_SRC/$u"
  dst="/etc/systemd/system/$u"
  if [ ! -f "$src" ]; then
    echo "❌ 缺少 unit 源文件: $src" >&2
    echo "   (从仓库 02AgenticOrcha/deploy/systemd/ 拷到 $UNIT_SRC/)" >&2
    exit 1
  fi
  new_md5="$(md5sum "$src" | cut -d' ' -f1)"
  old_md5="$(md5sum "$dst" 2>/dev/null | cut -d' ' -f1 || echo none)"
  [ -n "$old_md5" ] || old_md5=none
  # 目标是不是软链 —— 决定要不要无条件替换。
  # **软链必须换成实体文件, 哪怕内容一模一样**:
  # 旧形态是指向 current/systemd/<unit> 的软链, 而新 release 里**没有 systemd/ 目录**
  # —— current 一翻转软链就悬空, systemd 报 "Unit ... not found",
  # 该服务从此**不再被 systemd 托管**: 进程还在跑, 但一挂就再也拉不起来
  # (第 7 轮修的自愈能力直接归零)。
  # 2026-11-09 在 Orcha 生产上真踩到: gateway / console 两个 unit 变成 not-found,
  # 部署脚本在 restart 那一步报 "Unit not found" 退出 5。
  is_link=no
  if [ -L "$dst" ]; then is_link=yes; fi
  if [ "$new_md5" = "$old_md5" ] && [ "$is_link" = "no" ]; then
    echo "   unit $u: 未变化 ($new_md5)"
    continue
  fi
  if [ "$is_link" = "yes" ]; then
    echo "   unit $u: 软链 → 实体文件 ($old_md5 → $new_md5)"
  else
    echo "   unit $u: $old_md5 → $new_md5 (更新)"
  fi
  # rm 再 install: install 会**穿过软链**写进 release 目录里那份
  # (unit 现在可能还指向 current), 那等于就地改 release → SHA256SUMS 失效。
  rm -f "$dst"
  install -m 0644 -o root -g root "$src" "$dst"
  UNIT_CHANGED=1
done
if [ "$UNIT_CHANGED" = "1" ]; then
  systemctl daemon-reload
fi

# ── 5. 切 current symlink (原子) ─────────────────────────
ln -sfn "releases/$VER" "$CURRENT_LINK"
echo "→ $CURRENT_LINK → releases/$VER"

# 翻完 current 立刻确认 systemd 仍然认得每一个 unit ——
# 悬空软链的后果不是「服务起不来」, 而是**服务再也不会被自动拉起**
# (LoadState=not-found 时 systemd 连 restart 都做不了)。
# 这里不通过就停, 宁可不发版也不要留一个不被托管的服务在线上。
for u in $UNITS; do
  load_state="$(systemctl show "$u" -p LoadState --value 2>/dev/null || echo unknown)"
  if [ "$load_state" != "loaded" ]; then
    echo "❌ $u 的 LoadState=$load_state —— systemd 不认这个 unit, 中止部署(不重启服务)" >&2
    exit 1
  fi
done

# ── 6. 维护静态路径的 symlink ───────────────────────────
# Console jar (Java unit 直接读 /opt/console/agenticorcha-console-web.jar)
install -d -m 0755 /opt/console
ln -sfn "$CURRENT_LINK/console/agenticorcha-console-web.jar" /opt/console/agenticorcha-console-web.jar

# 两个 SPA dist
# 注意:必须先 rm 旧的 (可能是普通目录),再 ln -sfn,否则 ln 会把 symlink
# 创建在旧目录内部 (e.g. /var/www/console/dist/dist → ...),nginx 仍服务旧 dist.
# 这是 2026-09-30 复现的 bug:ed7adba SSO fix 部署后 console jar 换了但 /admin/assets/
# 仍 serve 9-25 老 bundle,因为 /var/www/console/dist 是普通目录、不是 symlink.
for p in /var/www/orcha/dist /var/www/console/dist; do
  rm -rf "$p"
  ln -sfn "$(case "$p" in
    */orcha/dist)   echo "$CURRENT_LINK/orcha/dist";;
    */console/dist) echo "$CURRENT_LINK/console/dist";;
  esac)" "$p"
done

# nginx SSL conf: 真正 install 到 /etc/nginx/conf.d/, 让 repo 成为 source of truth
# (之前是手动维护在 ECS 上, 跟 repo deploy/nginx/orcha.fipai.cn-ssl.conf 长期 drift).
# syntax test 失败时 abort, 不 reload, 避免线上 nginx crash.
if [ -f "$CURRENT_LINK/nginx/orcha.fipai.cn-ssl.conf" ]; then
  echo "→ install nginx conf → /etc/nginx/conf.d/orcha.fipai.cn-ssl.conf"
  install -m 0644 -o root -g root "$CURRENT_LINK/nginx/orcha.fipai.cn-ssl.conf" /etc/nginx/conf.d/orcha.fipai.cn-ssl.conf
  if nginx -t 2>/dev/null; then
    systemctl reload nginx
    echo "   nginx reloaded"
  else
    echo "❌ nginx -t failed, NOT reloading (线上不受影响, 但新 conf 没生效)" >&2
    nginx -t >&2
  fi
fi

echo "→ symlink 已切"

# ── 7. chown (SystemD hardening 要求 wangsheng 可写) ──────
chown -R wangsheng:wangsheng "$DEST" 2>/dev/null || true

# ── 8. 重启服务 ───────────────────────────────────────────
if [ "$SKIP_RESTART" = "0" ]; then
  echo "→ reload systemd + restart 3 个 unit"
  systemctl daemon-reload
  systemctl reset-failed orcha-gateway.service orcha-direct-llm.service fipai-console.service 2>/dev/null || true
  systemctl restart orcha-gateway.service
  systemctl restart orcha-direct-llm.service
  systemctl restart fipai-console.service

  echo
  echo "→ 等就绪 (JVM 要 ~25s; 重启完立刻 curl 只会拿到 502, 会被误读成部署失败)"
  wait_http "http://127.0.0.1:9998/health" "orcha-gateway"  200  60 || true
  wait_http "http://127.0.0.1:7998/health" "orcha-direct-llm" 200  60 || true
  wait_http "https://orcha.fipai.cn/admin/actuator/health" "fipai-console" 200 120 || true

  echo
  echo "→ 验证 (curl https://orcha.fipai.cn/...)"
  for p in / /api/v1/me /admin/ /admin/api/v1/me; do
    code="$(curl -sk -o /dev/null -w '%{http_code}' "https://orcha.fipai.cn$p" || echo 000)"
    echo "  $p → $code"
  done

  echo
  echo "✅ Deploy $VER 完成, current → releases/$VER"
  echo "   rollback: bash release-rollback.sh"
else
  echo "✅ Symlink 已切 (--skip-restart), 记得 systemctl restart orcha-gateway orcha-direct-llm fipai-console"
  if [ "$UNIT_CHANGED" = "1" ]; then
    echo "⚠️ 这次 unit 变了 (已 daemon-reload), 但 --skip-restart 没重启服务 →"
    echo "   新 unit 还没生效, 必须 systemctl restart 才能用上。"
  fi
fi