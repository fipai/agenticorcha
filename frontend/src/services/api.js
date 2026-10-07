/**
 * SSE 流式请求核心服务
 * 对接后端 Unified Gateway / Agent Gateway / DirectLLM
 */

const API_BASE = {
  UNIFIED: import.meta.env.DEV ? 'http://localhost:9998' : '',
  AGENT: import.meta.env.DEV ? 'http://localhost:8081' : '',
  DIRECTLLM: import.meta.env.DEV ? 'http://localhost:7998' : '',
}

/**
 * SSE 流式请求
 * @param {string} url - 完整请求 URL
 * @param {object} payload - 请求体
 * @param {function} onMessage - 消息回调 (data) => void
 * @param {function} onError - 错误回调 (error) => void
 * @param {function} onDone - 完成回调 () => void
 * @returns {AbortController} controller.abort() 可停止请求
 */
export function streamSSE(url, payload, { onMessage, onError, onDone }) {
  const controller = new AbortController()

  fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    signal: controller.signal,
  })
    .then(async (response) => {
      if (!response.ok) {
        const error = await response.text()
        throw new Error(`HTTP ${response.status}: ${error || response.statusText}`)
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''

      while (true) {
        const { done, value } = await reader.read()
        if (done) break

        buffer += decoder.decode(value, { stream: true })
        const lines = buffer.split('\n')
        buffer = lines.pop() || ''

        for (const line of lines) {
          const trimmed = line.trim()
          if (!trimmed) continue

          // 兼容两种帧格式：
          //   1) 标准 SSE:  data: {...}
          //   2) 裸 JSON:   {...}   (direct_llm 后端直接 yield json + '\n\n')
          let jsonStr = null
          if (trimmed.startsWith('data:')) {
            jsonStr = trimmed.slice(5).trim()
          } else {
            jsonStr = trimmed
          }

          try {
            const data = JSON.parse(jsonStr)
            onMessage?.(data)
          } catch (e) {
            // 忽略非 JSON 行（如 keep-alive、注释）
          }
        }
      }

      onDone?.()
    })
    .catch((e) => {
      if (e.name !== 'AbortError') {
        onError?.(e)
      }
    })

  return controller
}

/**
 * 从 SSE data 中提取文本内容
 * 支持多种后端格式
 */
export function extractTextFromSSEData(data) {
  if (!data) return ''

  // Unified Gateway 格式: { content: "..." }
  if (data.content) return data.content

  // Agent /api/chat 格式: { event: "text", payload: "..." }
  if (data.event === 'text' && data.payload) return data.payload

  // Partner /api/partner/chat 格式: { type: "generating", content: "..." }
  if (data.type === 'generating' && data.content) return data.content

  // DirectLLM 格式: { type: "caption", content: "..." }
  if (data.type === 'caption' && data.content) return data.content

  // 通用兜底
  if (typeof data === 'string') return data

  return ''
}

/**
 * 判断 SSE data 是否表示结束
 */
export function isSSEEnd(data) {
  if (!data) return false
  if (data.event === 'done') return true
  if (data.type === 'end') return true
  if (data.event === 'error') return true
  return false
}

/**
 * Unified Gateway 智能路由对话
 */
export function chatWithUnified(conversationId, message, env = {}, options = {}) {
  // PartnerEnv 按 camelCase alias 校验（userId/groupId/enterpriseId/pigFarmId），
  // 必须用 camelCase，否则 pydantic 422。
  const payload = {
    conversation_id: conversationId,
    user_chats: [{ role: 'user', content: message }],
    env: {
      userId: String(env.userId || env.user_id || 123),
      groupId: String(env.groupId || env.group_id || 456),
      enterpriseId: String(env.enterpriseId || env.enterprise_id || 789),
      pigFarmId: '0',
      ...env,
    },
    // agent_data 必填 — direct_llm 根据 llm_name 查 llm_config 决定走哪个真实 LLM。
    // 不填会导致所有字段默认为 None, _run() 里 float(None) / get_config(None) 直接抛 TypeError。
    agent_data: {
      role_name: options.roleName || 'Assistant',
      role_settings: options.roleSettings || '你是一个有帮助的助手',
      model_type: options.modelType || '1',
      model_name: options.modelName || 'deepseek-v4-flash',
      temperature: options.temperature || '0.7',
    },
  }

  if (options.agentId) {
    payload.agent_id = Number(options.agentId)
  }

  // single agent 要求至少一个 version_type=2 技能（resolve_owned_skills 校验），
  // 未显式选择时用默认 demo 技能。
  const skillName = options.skillName || 'demo-echo'
  payload.at_general_skill_info = { name: skillName }
  payload.general_skills_info = [{ name: skillName, name_cn: skillName, owner_type: 1, owner_id: '0', version_type: 2 }]

  return streamSSE(`${API_BASE.UNIFIED}/api/v1/chat`, payload, options)
}

/**
 * Agent Gateway 对话
 */
export function chatWithAgent(userId, sessionId, message, options = {}) {
  const payload = {
    user_id: userId,
    session_id: sessionId,
    message,
    model_id: options.modelId || 'default',
    owned_skills: options.ownedSkills || [],
    selected_skills: options.selectedSkills || [],
    debug: false,
    image_urls: [],
  }

  return streamSSE(`${API_BASE.AGENT}/api/chat`, payload, options)
}

/**
 * Partner API 对话
 */
export function chatWithPartner(conversationId, message, env = {}, options = {}) {
  const payload = {
    conversation_id: conversationId,
    feedback_id: `feedback-${Date.now()}`,
    env: {
      userId: String(env.userId || env.user_id || 0),
      enterpriseId: String(env.enterpriseId || env.enterprise_id || 0),
      groupId: String(env.groupId || env.group_id || 0),
      pigFarmId: String(env.pigFarmId || '0'),
    },
    user_chats: [{ role: 'user', content: message, fileUrl: null, fileType: null }],
    agent_data: {
      role_name: options.roleName || 'Assistant',
      role_settings: options.roleSettings || '你是一个农业助手',
      model_type: options.modelType || '1',
      model_name: options.modelName || 'deepseek-v4-flash',
    },
    ext_config: { system_id: options.systemId || '20' },
    zsk_knowledge: { knowledge_base_ids: options.knowledgeBaseIds || [] },
    debug: false,
  }

  if (options.skillName) {
    payload.at_general_skill_info = { name: options.skillName }
    payload.general_skills_info = [{ name: options.skillName, name_cn: options.skillName, owner_type: 1, owner_id: '0', version_type: 2 }]
  }

  return streamSSE(`${API_BASE.AGENT}/api/partner/chat`, payload, options)
}

/**
 * DirectLLM 数字人对话
 */
export function chatWithDirectLLM(conversationId, message, env = {}, options = {}) {
  const payload = {
    conversation_id: conversationId,
    feedback_id: `feedback-${Date.now()}`,
    agent_data: {
      role_name: options.roleName || '数字人助手',
      role_settings: options.roleSettings || '你是一个专业的农业助手',
      llm_name: options.llmName || 'deepseek-v4',
      temperature: options.temperature || '0.7',
    },
    env: {
      user_id: env.userId || env.user_id || 0,
      enterprise_id: env.enterpriseId || env.enterprise_id || 0,
      group_id: env.groupId || env.group_id || 0,
      device_id: env.deviceId || '0',
    },
    user_chats: [{ role: 'user', content: message, dataset_token: '' }],
    knowledge_base: [],
    zsk_knowledge: { knowledge_base_ids: [], knowledge_ids: [] },
    langflow: [],
    knowledge_base_type: 2,
  }

  return streamSSE(`${API_BASE.DIRECTLLM}/fast_direct_llm`, payload, options)
}

/**
 * 健康检查
 */
export async function checkHealth(service = 'UNIFIED') {
  const endpoints = {
    UNIFIED: `${API_BASE.UNIFIED}/health`,
    AGENT: `${API_BASE.AGENT}/healthz`,
    DIRECTLLM: `${API_BASE.DIRECTLLM}/health`,
  }

  try {
    const resp = await fetch(endpoints[service])
    return resp.ok
  } catch {
    return false
  }
}

/**
 * 批量健康检查
 */
export async function checkAllHealth() {
  const [unified, agent, directllm] = await Promise.all([
    checkHealth('UNIFIED'),
    checkHealth('AGENT'),
    checkHealth('DIRECTLLM'),
  ])
  return { unified, agent, directllm }
}
