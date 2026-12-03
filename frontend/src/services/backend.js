/**
 * 后端 API 服务配置
 */

// 生产构建必须走空串(同源相对路径 → nginx /api/ 反代)。
// 写死 localhost 会让浏览器打用户本机,线上全部静默失败。
// import.meta.env 在 vite 之外(单元测试用 node --test)不存在,取不到就当生产配置。
const ENV = import.meta.env ?? {}
const DEV_FALLBACK = Boolean(ENV.DEV)

const API_BASE = {
  UNIFIED: ENV.VITE_UNIFIED_URL || (DEV_FALLBACK ? 'http://localhost:9998' : ''),
  // 只用于健康检查。聊天入口 /direct-llm/fast_direct_llm 已收口:
  // direct_llm 现在要求内部令牌,浏览器拿不到共享密钥,nginx 也不再对外代理它。
  DIRECTLLM: ENV.VITE_DIRECTLLM_URL || (DEV_FALLBACK ? 'http://localhost:7998' : '/direct-llm'),
  // 控制面(Console):走同源 /admin/api/。生产 nginx 把 /admin/api/ 反代到 Console,
  // dev 下 vite proxy 把同样的路径转给本机 8088 —— 两边同形,不存在环境差异。
  // 注意这跟 UNIFIED 的 /api/ 不是同一个服务:gateway 只管运行时数据面,
  // 模型/流程/运行时版本/平台设置/交付物这些控制面数据在 Console 自己的 PG 里。
  CONTROL: ENV.VITE_CONTROL_URL || '/admin',
}

// 控制面 API 前缀。Console 侧的路径也是 /api/v1,但挂在 /admin 之下。
export const CONTROL_API = `${API_BASE.CONTROL}/api/v1`

export const ENDPOINTS = {
  // Unified Gateway (chat 走 streamSSE 直接拼 URL,跳过 UNIFIED_CHAT)
  UNIFIED_SKILLS: `${API_BASE.UNIFIED}/api/v1/skills`,
  UNIFIED_AGENTS: `${API_BASE.UNIFIED}/api/v1/agents`,
  UNIFIED_RESOURCES: `${API_BASE.UNIFIED}/api/v1/resources`,
  UNIFIED_SESSIONS: `${API_BASE.UNIFIED}/api/v1/sessions`,
  UNIFIED_ARTIFACTS: `${API_BASE.UNIFIED}/api/v1/artifacts`,
  UNIFIED_TASKS: `${API_BASE.UNIFIED}/api/v1/tasks`,
  UNIFIED_NOTIFICATIONS: `${API_BASE.UNIFIED}/api/v1/notifications`,
  UNIFIED_HEALTH: `${API_BASE.UNIFIED}/health`,

  // DirectLLM 健康检查
  DIRECTLLM_HEALTH: `${API_BASE.DIRECTLLM}/health`,
}

export { API_BASE }
