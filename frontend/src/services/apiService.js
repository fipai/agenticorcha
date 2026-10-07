/**
 * 完整 API 服务
 * 统一封装所有后端接口调用
 */

import { ENDPOINTS } from './backend'
import { getAuthHeaders } from './auth'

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
 * GET 请求
 */
async function get(endpoint) {
  const response = await fetch(endpoint, {
    method: 'GET',
    headers: {
      ...getAuthHeaders(),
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
    headers: getAuthHeaders(),
    body: JSON.stringify(body),
  })
  await checkResponse(response)
  return response.json()
}

// ==================== 认证接口 ====================

/**
 * 获取当前用户信息
 * 调 /api/v1/me(由 unified gateway 提供),从 JWT claim 读真实姓名/邮箱/头像。
 * 失败时 fallback 到 mock,保持旧逻辑不报错。
 *
 * 注意: 不在这里硬编码 "飞谱公司" / "平台管理员" — 这些是供应商 / 角色标签,
 * 必须从后端拿 (tenant API / platform_roles). Mock fallback 只放中性空值,
 * 由 UI 层判断是否渲染对应区域 (Sidebar 根据 isAdmin 决定是否显示 /admin 入口)。
 *
 * Phase 5 (Plan B): cookie SSO — 浏览器自动带 fip_access_token (Domain=.fipai.cn),
 * 网关 _AuthMiddleware 已支持 cookie→Bearer. 不再 send Authorization header,
 * 否则 stale localStorage token 会被网关优先使用导致 JWT 验证失败 401.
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
    console.warn('[fetchCurrentUser] fallback to empty user', e)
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
  try {
    return await get(ENDPOINTS.UNIFIED_SKILLS, {
      params: {
        group_id: groupId || 456,
        user_id: userId || 123,
        enterprise_id: enterpriseId || 789,
        is_farm: isFarm,
        conversation_id: conversationId || '',
      },
    })
  } catch (e) {
    console.warn('fetchSkillList failed:', e)
    throw e
  }
}

/**
 * 获取智能体列表
 */
export async function fetchAgentList() {
  try {
    return await get(ENDPOINTS.UNIFIED_AGENTS)
  } catch (e) {
    console.warn('fetchAgentList failed, using fallback:', e)
    return getFallbackAgents()
  }
}

// ==================== 资源接口 ====================

/**
 * 获取知识库列表
 */
export async function fetchKnowledgeBase() {
  try {
    return await get(`${ENDPOINTS.UNIFIED_RESOURCES}?type=kb`)
  } catch (e) {
    console.warn('fetchKnowledgeBase failed:', e)
    return getFallbackResources().kb
  }
}

/**
 * 获取数据集列表
 */
export async function fetchDatasets() {
  try {
    return await get(`${ENDPOINTS.UNIFIED_RESOURCES}?type=ds`)
  } catch (e) {
    console.warn('fetchDatasets failed:', e)
    return getFallbackResources().ds
  }
}

/**
 * 获取指标库列表
 */
export async function fetchMetrics() {
  try {
    return await get(`${ENDPOINTS.UNIFIED_RESOURCES}?type=metric`)
  } catch (e) {
    console.warn('fetchMetrics failed:', e)
    return getFallbackResources().metric
  }
}

// ==================== 会话接口 ====================

/**
 * 获取历史会话列表
 */
export async function fetchSessionList() {
  try {
    return await get(ENDPOINTS.UNIFIED_SESSIONS)
  } catch (e) {
    console.warn('fetchSessionList failed:', e)
    return getFallbackSessions()
  }
}

/**
 * 获取会话详情（含完整消息历史）
 */
export async function fetchSessionDetail(sessionId) {
  try {
    const data = await get(`${ENDPOINTS.UNIFIED_SESSIONS}/${sessionId}`)
    if (data && data.error === 'session_not_found') {
      throw new Error('会话不存在或已被删除')
    }
    return data
  } catch (e) {
    console.warn('fetchSessionDetail failed:', e)
    throw e
  }
}

/**
 * 删除会话
 */
export async function deleteSession(sessionId) {
  // TODO: 真实接口
  console.log('deleteSession:', sessionId)
  return { success: true }
}

// ==================== 产出物接口 ====================

/**
 * 获取产出物列表
 */
export async function fetchArtifactList() {
  try {
    return await get(ENDPOINTS.UNIFIED_ARTIFACTS)
  } catch (e) {
    console.warn('fetchArtifactList failed:', e)
    return getFallbackArtifacts()
  }
}

/**
 * 下载产出物
 */
export async function downloadArtifact(artifactId) {
  // TODO: 真实接口
  console.log('downloadArtifact:', artifactId)
}

// ==================== 任务接口 ====================

/**
 * 获取任务列表
 */
export async function fetchTaskList() {
  try {
    return await get(ENDPOINTS.UNIFIED_TASKS)
  } catch (e) {
    console.warn('fetchTaskList failed:', e)
    return getFallbackTasks()
  }
}

/**
 * 更新任务状态
 */
export async function updateTaskStatus(taskId, status) {
  // TODO: 真实接口
  console.log('updateTaskStatus:', taskId, status)
  return { success: true }
}

// ==================== 通知接口 ====================

/**
 * 获取通知列表
 */
export async function fetchNotificationList() {
  try {
    return await get(ENDPOINTS.UNIFIED_NOTIFICATIONS)
  } catch (e) {
    console.warn('fetchNotificationList failed:', e)
    return getFallbackNotifications()
  }
}

/**
 * 标记通知已读
 */
export async function markNotificationRead(notificationId) {
  // TODO: 真实接口
  console.log('markNotificationRead:', notificationId)
  return { success: true }
}

/**
 * 标记全部已读
 */
export async function markAllNotificationsRead() {
  // TODO: 真实接口
  return { success: true }
}

// ==================== 健康检查 ====================

/**
 * 检查服务健康状态
 */
export async function checkServiceHealth(service) {
  const endpoints = {
    unified: ENDPOINTS.UNIFIED_HEALTH,
    agent: ENDPOINTS.AGENT_HEALTH,
    directllm: ENDPOINTS.DIRECTLLM_HEALTH,
  }

  try {
    const response = await fetch(endpoints[service])
    return response.ok
  } catch {
    return false
  }
}

/**
 * 检查所有服务
 */
export async function checkAllServicesHealth() {
  const [unified, agent, directllm] = await Promise.all([
    checkServiceHealth('unified'),
    checkServiceHealth('agent'),
    checkServiceHealth('directllm'),
  ])
  return { unified, agent, directllm }
}

// ==================== Fallback 数据 ====================

function getFallbackAgents() {
  return [
    { id: 1, name: '销售分析', desc: '自动生成周报', icon: '📊', bg: '#FFF7ED', color: '#F97316', status: 'active', category: '数据分析' },
    { id: 2, name: '财报解读', desc: '财报生成与解读', icon: '📈', bg: '#F5F3FF', color: '#7C3AED', status: 'pending', category: '数据分析' },
    { id: 3, name: '客服助手', desc: '智能问答', icon: '🤖', bg: '#ECFDF5', color: '#059669', status: 'active', category: '客服' },
    { id: 4, name: '运维助手', desc: '故障排查', icon: '🛠', bg: '#FFFBEB', color: '#D97706', status: 'active', category: '运维' },
    { id: 5, name: '竞品分析', desc: '市场情报', icon: '🔍', bg: '#FEF2F2', color: '#DC2626', status: 'pending', category: '数据分析' },
    { id: 6, name: '合规审查', desc: '文档合规检查', icon: '📋', bg: '#E0F2FE', color: '#0EA5E9', status: 'active', category: '内容生成' },
    { id: 7, name: '文案助手', desc: '营销文案写作', icon: '✍️', bg: '#FCE7F3', color: '#DB2777', status: 'offline', category: '内容生成' },
    { id: 8, name: '数据清洗', desc: '数据预处理', icon: '🧹', bg: '#E0E7FF', color: '#4F46E5', status: 'active', category: '数据分析' },
  ]
}

function getFallbackResources() {
  return {
    kb: [
      { id: 1, title: '产品手册 v2.1', meta: 'PDF · 15页 · 更新于2026-07-20' },
      { id: 2, title: '销售数据', meta: 'Excel · 12MB · 更新于2026-07-22' },
      { id: 3, title: '竞品分析报告', meta: 'PDF · 8页 · 更新于2026-07-18' },
    ],
    ds: [
      { id: 11, title: '2026年销售明细', meta: '50万行 · 2026年度' },
      { id: 12, title: '客户信息表', meta: '12万行 · 含联系方式' },
      { id: 13, title: '产品库存数据', meta: '实时更新' },
    ],
    metric: [
      { id: 21, title: 'GMV 总成交额', meta: '环比 +12.5%' },
      { id: 22, title: '转化率', meta: '3.8% · 较上月提升0.2%' },
      { id: 23, title: '客单价', meta: '¥2,350 · 稳定' },
    ],
  }
}

function getFallbackSessions() {
  return [
    { id: 1, title: '生成上周销售周报', time: '2026-07-22 14:30', agent: '销售分析', status: 'completed' },
    { id: 2, title: '华东区域异常分析', time: '2026-07-22 10:15', agent: '销售分析', status: 'completed' },
    { id: 3, title: '对比去年同比数据', time: '2026-07-21 16:45', agent: '财报解读', status: 'completed' },
    { id: 4, title: '客服咨询-退货流程', time: '2026-07-21 09:20', agent: '客服助手', status: 'pending' },
    { id: 5, title: '服务器日志排查', time: '2026-07-20 18:00', agent: '运维助手', status: 'completed' },
  ]
}

function getFallbackArtifacts() {
  return [
    { id: 1, title: '华东区销售周报.pptx', type: '文档', time: '2026-07-22 14:35', icon: 'fa-file-powerpoint', color: '#EF4444' },
    { id: 2, title: '华南区销售周报.pdf', type: '文档', time: '2026-07-22 14:36', icon: 'fa-file-pdf', color: '#EF4444' },
    { id: 3, title: '销售数据明细.xlsx', type: '报表', time: '2026-07-22 14:40', icon: 'fa-file-excel', color: '#16A34A' },
    { id: 4, title: '月度看板报表', type: '看板', time: '2026-07-21 17:00', icon: 'fa-chart-bar', color: '#3B82F6' },
    { id: 5, title: '竞品分析报告.docx', type: '文档', time: '2026-07-20 11:20', icon: 'fa-file-word', color: '#2563EB' },
  ]
}

function getFallbackTasks() {
  return [
    { id: 1, type: 'auto', name: '每日销售日报', desc: '每天 09:00 自动生成', status: '启用', time: '每日 09:00' },
    { id: 2, type: 'auto', name: '周度竞品分析', desc: '每周一 08:00 自动抓取', status: '待执行', time: '每周一 08:00' },
    { id: 3, type: 'auto', name: '月度财报生成', desc: '每月1日 07:00 生成', status: '已暂停', time: '每月1日 07:00' },
    { id: 4, type: 'review', name: '新Agent发布审核', desc: '「竞品分析助手」v3.2 待审核', status: '待审核', time: '提交于 2026-07-22' },
    { id: 5, type: 'review', name: '数据脱敏申请', desc: '销售数据集申请脱敏处理', status: '处理中', time: '申请于 2026-07-21' },
    { id: 6, type: 'review', name: '技能上线审批', desc: '新技能「舆情分析」待审批', status: '待审核', time: '提交于 2026-07-20' },
  ]
}

function getFallbackNotifications() {
  return [
    { id: 1, title: '销售周报生成完成', desc: 'Agent 已生成本周销售周报，请前往产出物查看。', time: '10分钟前', read: false, icon: 'fa-check-circle', color: '#10B981' },
    { id: 2, title: '模型调用超时告警', desc: 'Agent「客服助手」在 12:30 调用模型超时，请检查模型网关状态。', time: '1小时前', read: false, icon: 'fa-exclamation-triangle', color: '#D97706' },
    { id: 3, title: '新版本发布通知', desc: 'Agent「竞品分析助手」v3.2 已成功发布，灰度比例 10%。', time: '昨天', read: false, icon: 'fa-info-circle', color: '#3B82F6' },
    { id: 4, title: '系统升级完成', desc: '平台已升级至 v2.1，新增多Agent协作能力。', time: '2天前', read: true, icon: 'fa-check-circle', color: '#10B981' },
  ]
}
