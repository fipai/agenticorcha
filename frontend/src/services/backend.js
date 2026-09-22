/**
 * 后端 API 服务配置
 */

// 生产构建必须走空串(同源相对路径 → nginx /api/ 反代)。
// 写死 localhost 会让浏览器打用户本机,线上全部静默失败。
const DEV_FALLBACK = import.meta.env.DEV

const API_BASE = {
  UNIFIED: import.meta.env.VITE_UNIFIED_URL || (DEV_FALLBACK ? 'http://localhost:9998' : ''),
  AGENT: import.meta.env.VITE_AGENT_URL || (DEV_FALLBACK ? 'http://localhost:8081' : ''),
  DIRECTLLM: import.meta.env.VITE_DIRECTLLM_URL || (DEV_FALLBACK ? 'http://localhost:7998' : ''),
}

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

  // Agent / DirectLLM 健康检查
  AGENT_HEALTH: `${API_BASE.AGENT}/healthz`,
  DIRECTLLM_HEALTH: `${API_BASE.DIRECTLLM}/health`,
}

export { API_BASE }
