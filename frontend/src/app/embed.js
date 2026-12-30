/**
 * 被 home.fipai.cn 工作台嵌进 iframe 时的判定与通信。
 *
 * 判定**不能只看 `?embed=1`**：iframe 内部导航（点进 /tasks/reviews、浏览器后退）
 * 会把 query 丢掉，页面就画回自己的侧栏。所以只要在 iframe 里就算 embed 态 ——
 * 谁能把我们嵌进来由 nginx 的 CSP `frame-ancestors` 白名单管，不靠这个参数。
 */

export function inIframe(win = window) {
  try {
    return win.self !== win.top
  } catch {
    // 跨源父窗口访问 window.top 会抛 —— 那正好说明我们在 iframe 里。
    return true
  }
}

export function isEmbeddedSearch(search, framed) {
  return framed || new URLSearchParams(search || '').get('embed') === '1'
}

export function isEmbedded(win = window) {
  return isEmbeddedSearch(win.location.search, inIframe(win))
}

/**
 * postMessage 的目标源。ancestorOrigins 只有 WebKit/Chromium 有，
 * Firefox 拿不到就退回 '*' —— 消息本身不含敏感信息，且外壳侧会校验
 * origin + event.source，父窗口冒充不了。
 */
export function shellTargetOrigin(win = window) {
  const origins = win.location.ancestorOrigins
  if (origins && origins.length > 0) return origins[0]
  return '*'
}

export function postToShell(message, win = window) {
  if (!inIframe(win)) return
  win.parent.postMessage(message, shellTargetOrigin(win))
}

/**
 * 统一登录页地址。必须传**绝对地址**：登录页把不带协议头的值当站内路径处理，
 * 登录完会停在 home.fipai.cn 而不是回到本子域。
 */
export function loginUrl(href) {
  return 'https://home.fipai.cn/login?redirect=' + encodeURIComponent(href)
}
