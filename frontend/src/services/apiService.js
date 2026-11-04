/**
 * 完整 API 服务
 * 统一封装所有后端接口调用
 *
 * 鉴权：走跨子域 cookie SSO（fip_access_token, Domain=.fipai.cn）。
 * 不发 Authorization header —— 网关里 header 优先于 cookie，老 mock 时代
 * 留在 localStorage 的假 token 会顶掉 cookie 导致 401（见 App.jsx 顶部注释）。
 */

import { ENDPOINTS } from './backend'

// ==================== 工具函数 ====================

/**
 * 检查响应是否成功
 */
async function checkResponse(response) {
  if (!response.ok) {
    const error = await response.text()
    throw new Error(error || `HTTP ${response.status}`)
  }
  return response
}

// ==================== 通用请求 ====================

/**
 * GET 请求。params 会拼成 query string。
 */
async function get(endpoint, params) {
  let url = endpoint
  if (params) {
    const qs = new URLSearchParams()
    Object.entries(params).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') qs.append(k, v)
    })
    const s = qs.toString()
    if (s) url += (url.includes('?') ? '&' : '?') + s
  }
  const response = await fetch(url, {
    method: 'GET',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
    },
  })
  await checkResponse(response)
  return response.json()
}

/**
 * POST 请求（JSON body）
 */
async function post(endpoint, body) {
  const response = await fetch(endpoint, {
    method: 'POST',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body ?? {}),
  })
  await checkResponse(response)
  return response.json()
}

// ==================== 认证接口 ====================

/**
 * 获取当前用户信息
 * 调 /api/v1/me（由 unified gateway 提供），从 JWT claim 读真实姓名/邮箱/头像。
 *
 * 注意: 不在这里硬编码 "飞谱公司" / "平台管理员" — 这些是供应商 / 角色标签,
 * 必须从后端拿 (tenant API / platform_roles)。取不到时只放中性空值,
 * 由 UI 层判断是否渲染对应区域 (Sidebar 根据 isAdmin 决定是否显示 /admin 入口)。
 */
export async function fetchCurrentUser() {
  try {
    const r = await fetch('/api/v1/me', {
      credentials: 'include',
    })
    if (!r.ok) throw new Error(`HTTP ${r.status}`)
    const d = await r.json()
    const roles = d.platform_roles || []
    return {
      id: String(d.id ?? ''),
      username: d.username || 'user',
      name: d.display_name || d.name || d.username || '用户',
      email: d.email || '',
      // 平台角色 (e.g., "platform_admin"), UI 层按需展示, 不在这里翻成中文标签
      platformRoles: roles,
      isAdmin: roles.includes('platform_admin'),
      // tenant_id 是真实值 (不再硬编码 "飞谱公司"); UI 用它做展示或 fetch tenant name
      tenantId: d.tenant_id || '',
      avatar: d.avatar_url || null,
    }
  } catch (e) {
    console.warn('[fetchCurrentUser] 未取到身份信息', e)
    return {
      id: '',
      username: '',
      name: '',
      email: '',
      platformRoles: [],
      isAdmin: false,
      tenantId: '',
      avatar: null,
    }
  }
}

// ==================== 智能体/技能 ====================

/**
 * 获取技能列表（Unified Gateway）
 * 注：unified 端 list 走 GET（query 参数），POST 留给 create_skill（Console）。
 */
export async function fetchSkillList({ groupId, userId, enterpriseId, conversationId, isFarm = false } = {}) {
  // 只在真有值时才带身份参数。456/123/789 是旧 demo 环境的固定值，
  // 拿它们去查"用户可用技能"只会换回一份编造的技能列表。
  return get(ENDPOINTS.UNIFIED_SKILLS, {
    group_id: groupId,
    user_id: userId,
    enterprise_id: enterpriseId,
    is_farm: isFarm,
    conversation_id: conversationId || '',
  })
}

/**
 * 获取智能体列表
 */
export async function fetchAgentList() {
  return get(ENDPOINTS.UNIFIED_AGENTS)
}

// ==================== 资源接口 ====================

/**
 * 获取知识库列表
 */
export async function fetchKnowledgeBase() {
  return get(ENDPOINTS.UNIFIED_RESOURCES, { type: 'kb' })
}

/**
 * 获取数据集列表
 */
export async function fetchDatasets() {
  return get(ENDPOINTS.UNIFIED_RESOURCES, { type: 'ds' })
}

/**
 * 获取指标库列表
 */
export async function fetchMetrics() {
  return get(ENDPOINTS.UNIFIED_RESOURCES, { type: 'metric' })
}

// ==================== 会话接口 ====================

/**
 * 获取历史会话列表
 */
export async function fetchSessionList() {
  return get(ENDPOINTS.UNIFIED_SESSIONS)
}

/**
 * 获取会话详情（含完整消息历史）
 */
export async function fetchSessionDetail(sessionId) {
  const data = await get(`${ENDPOINTS.UNIFIED_SESSIONS}/${sessionId}`)
  if (data && data.error === 'session_not_found') {
    throw new Error('会话不存在或已被删除')
  }
  return data
}

// ==================== 产出物接口 ====================

/**
 * 获取产出物列表
 */
export async function fetchArtifactList() {
  return get(ENDPOINTS.UNIFIED_ARTIFACTS)
}

// ==================== 任务接口 ====================

/**
 * 获取任务列表
 */
export async function fetchTaskList() {
  return get(ENDPOINTS.UNIFIED_TASKS)
}

// ==================== 通知接口 ====================

/**
 * 获取通知列表
 */
export async function fetchNotificationList() {
  return get(ENDPOINTS.UNIFIED_NOTIFICATIONS)
}

/**
 * 标记通知已读
 */
export async function markNotificationRead(notificationId) {
  return post(`${ENDPOINTS.UNIFIED_NOTIFICATIONS}/${notificationId}/read`)
}

/**
 * 标记全部已读
 */
export async function markAllNotificationsRead() {
  return post(`${ENDPOINTS.UNIFIED_NOTIFICATIONS}/read-all`)
}

// ==================== 健康检查 ====================

/**
 * 检查服务健康状态（健康检查在 services/api.js 里，见 checkHealth）
 */
