#!/usr/bin/env bash
# release-rollback.sh — 切回上一个版本.
#
# 用法:
#   sudo bash release-rollback.sh              # 切回 .prev
#   sudo bash release-rollback.sh <ver>        # 切到任意已存版本
#   sudo bash release-rollback.sh <ver> --force # 目标校验不过也强回滚
#
# 设计约定:
#   · 只回滚**代码**(jar / SPA / nginx conf), **不碰 systemd unit** ——
#     unit 是部署单元, 装在 /etc/systemd/system/ 下, 不跟 release 走。
#     以前这里是 `ln -sfn "$CURRENT_LINK/systemd/$u.service" ...`,
#     于是回滚会把旧 release 里的旧 unit 一起装回去, 把修好的自愈参数装没了。
#   · 回滚前**校验目标 release 的 SHA256SUMS** —— 出事时唯一能用的那个
#     release 如果校验不过是坏的, 回滚过去只会把服务换成另一份坏东西。

set -euo pipefail

ORCHA_ROOT=/opt/orcha
RELEASES_DIR="$ORCHA_ROOT/releases"
CURRENT_LINK="$ORCHA_ROOT/current"

[ "$(id -u)" = "0" ] || { echo "❌ 必须 root" >&2; exit 1; }

TARGET=""
FORCE=0
for a in "$@"; do
  case "$a" in
    --force) FORCE=1 ;;
    *) TARGET="$a" ;;
  esac
done

if [ -n "$TARGET" ]; then
  [ -d "$RELEASES_DIR/$TARGET" ] || { echo "❌ $RELEASES_DIR/$TARGET 不存在"; exit 1; }
else
  # -e 会跟随软链,断链的 .prev 会被判成「不存在」→ 报错误的原因。
  # 用 -e || -L:只要这个路径存在(哪怕是断链)就往下走,由下面的目标存在性
  # 检查去报「回滚目标不存在」——那才是真正的原因。
  [ -e "$ORCHA_ROOT/.prev" ] || [ -L "$ORCHA_ROOT/.prev" ] || { echo "❌ 没有 .prev (上次 deploy 没记过)"; exit 1; }
  # .prev 有两种形态:
  #   软链 → readlink -f 拿到 releases/<ver>,basename 就是版本号
  #   目录副本(旧版 release-deploy.sh 用 cp -al 造的)→ readlink -f 拿到
  #     /opt/orcha/.prev,basename 是 ".prev" —— 拼出来的 releases/.prev
  #     根本不存在,current 会指向空,服务直接起不来。
  # 目录形态改读它自己的 VERSION 文件(每个 release 里都有)。
  if [ -L "$ORCHA_ROOT/.prev" ]; then
    TARGET="$(basename "$(readlink -f "$ORCHA_ROOT/.prev")")"
  elif [ -f "$ORCHA_ROOT/.prev/VERSION" ]; then
    TARGET="$(cat "$ORCHA_ROOT/.prev/VERSION")"
  else
    echo "❌ .prev 既不是软链也没有 VERSION 文件,不知道该回滚到哪" >&2
    exit 1
  fi
fi

# 目标必须真的存在 —— 否则 current 会指向空目录,3 个 unit 全挂。
# 这条检查在旧版脚本里只在显式传参时才做,不带参回滚时完全没查。
[ -d "$RELEASES_DIR/$TARGET" ] || { echo "❌ 回滚目标 $RELEASES_DIR/$TARGET 不存在"; exit 1; }

# ── 目标 release 的完整性校验 ──────────────────────────────
# 完整性校验 —— **任何不是 OK 的行都算失败**。
#   旧写法 `grep ': FAILED$'` 只认「以 FAILED 结尾」的行, 漏掉两类真实坏法:
#     · `FAILED open or read`   —— 文件在但读不了(权限/IO)
#     · `No such file or directory` —— 清单里有、文件没了
#   这两种都会被旧判据放过去 ⇒ 回滚一份坏 release。
#   排除两类不算失败的行:
#     ① `./SHA256SUMS: FAILED` —— 存量 release 的清单含自引用行(旧 build 脚本
#        用 `> SHA256SUMS` 重定向, shell 先创建目标文件, find 再把它算进清单),
#        那一行永远 FAILED。不排除 ⇒ 存量 release 全被拒 ⇒ 回滚路径直接断掉。
#     ② `sha256sum: WARNING: …` —— sha256sum 对上面那个自引用行打的汇总警告。
if [ -f "$RELEASES_DIR/$TARGET/SHA256SUMS" ]; then
  if [ ! -s "$RELEASES_DIR/$TARGET/SHA256SUMS" ]; then
    BAD="(SHA256SUMS 是空文件, 等于没校验)"
  else
    CHECK_OUT="$( cd "$RELEASES_DIR/$TARGET" && sha256sum -c SHA256SUMS 2>&1 || true )"
    BAD="$(printf '%s\n' "$CHECK_OUT" \
            | grep -vE '^$' \
            | grep -vE ': OK$' \
            | grep -vE '(^|/)SHA256SUMS: FAILED$' \
            | grep -vE '^sha256sum: WARNING:' \
            || true)"
  fi
  if [ -n "$BAD" ]; then
    echo "❌ 目标 release $TARGET 校验不过 (文件与 SHA256SUMS 对不上):" >&2
    echo "$BAD" | sed 's/^/   /' >&2
    if [ "$FORCE" = "1" ]; then
      echo "   --force: 强行回滚" >&2
    else
      echo "   这份 release 被就地改过, 回滚过去等于换一份坏东西。" >&2
      echo "   确认要回滚就加 --force。" >&2
      exit 1
    fi
  else
    echo "→ 目标 release $TARGET 校验通过"
  fi
else
  # 没有清单 = 没法证明这份 release 是完好的 —— 出事时唯一能回滚的那个
  # 不该是「不知道坏没坏」的那份。fail-closed, --force 才放行。
  echo "❌ 目标 release $TARGET 没有 SHA256SUMS, 无法校验完整性" >&2
  if [ "$FORCE" = "1" ]; then
    echo "   --force: 强行回滚" >&2
  else
    echo "   确认要回滚就加 --force。" >&2
    exit 1
  fi
fi

echo "→ 切 current → releases/$TARGET"
ln -sfn "releases/$TARGET" "$CURRENT_LINK"

# 同步静态路径 symlink —— **不含 systemd unit**
ln -sfn "$CURRENT_LINK/console/agenticorcha-console-web.jar" /opt/console/agenticorcha-console-web.jar
# 必须先 rm 再 ln: 目标可能是**普通目录**(历史上 /var/www/console/dist 就是),
# 那时 ln 会把 symlink 创建在旧目录内部(/var/www/console/dist/dist → ...),
# nginx 照样服务旧 dist —— 2026-09-30 复现过, 表现为「jar 换了但 assets 还是老 bundle」。
for p in /var/www/orcha/dist /var/www/console/dist; do
  rm -rf "$p"
  ln -sfn "$(case "$p" in
    */orcha/dist)   echo "$CURRENT_LINK/orcha/dist";;
    */console/dist) echo "$CURRENT_LINK/console/dist";;
  esac)" "$p"
done

# nginx conf **不回滚** —— 有意为之:
#   它装在 /etc/nginx/conf.d/ 下已经是实体文件(不是软链), 内容是站点路由
#   (静态目录 /api 代理端口 / 证书路径), 不随代码版本变化;
#   而 release 里那份可能更旧, 回滚时换上它反而可能把站点弄坏。
#   deploy 装新 conf、rollback 保留现有 conf, 这个不对称是刻意的。

echo "ℹ️  systemd unit 不随回滚变动 (部署单元不跟 release 走)"
for u in orcha-gateway orcha-direct-llm fipai-console; do
  old_file="$RELEASES_DIR/$TARGET/systemd/$u.service"
  [ -f "$old_file" ] || continue
  OLD_MD5="$(md5sum "$old_file" | cut -d' ' -f1)"
  CUR_MD5="$(md5sum "/etc/systemd/system/$u.service" 2>/dev/null | cut -d' ' -f1 || echo none)"
  [ -n "$CUR_MD5" ] || CUR_MD5=none
  if [ "$OLD_MD5" != "$CUR_MD5" ]; then
    echo "ℹ️  目标 release 里那份 $u.service 与线上不同 ($OLD_MD5 vs $CUR_MD5), 已忽略 —"
    echo "    要换 unit 请单独从仓库 02AgenticOrcha/deploy/systemd/ 同步。"
  fi
done

# 重启
systemctl daemon-reload
systemctl restart orcha-gateway.service orcha-direct-llm.service fipai-console.service

# 等就绪。JVM 从进程起来到能服务要 ~25 秒, 旧版脚本重启完立刻 curl,
# 拿到的 502 会被误读成「回滚失败」, 其实只是启动延迟。
echo "→ 等就绪 (JVM 要 ~25s)"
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
wait_http "http://127.0.0.1:9998/health" "orcha-gateway"  200  60 || true
wait_http "http://127.0.0.1:7998/health" "orcha-direct-llm" 200  60 || true
wait_http "https://orcha.fipai.cn/admin/actuator/health" "fipai-console" 200 120 || true

echo
echo "→ 验证"
for p in / /api/v1/me /admin/ /admin/api/v1/me; do
  code="$(curl -sk -o /dev/null -w '%{http_code}' "https://orcha.fipai.cn$p" || echo 000)"
  echo "  $p → $code"
done

echo
echo "✅ Rollback 到 $TARGET 完成"
