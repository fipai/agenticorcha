/**
 * SSE 流式请求核心服务
 * 对接后端 Unified Gateway / DirectLLM
 */

import { API_BASE } from './backend'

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

// 过程帧：占位提示 / 检索提示。不是回答正文，拼进去会让用户第一眼看到
// "正在思考/处理中" 这种内部状态串（direct_llm 的 status 帧）。
const SSE_STATUS_TYPES = new Set(['status', 'caption_search'])

export function extractTextFromSSEData(data) {
  if (!data) return ''

  if (typeof data === 'string') return data

  if (data.type && SSE_STATUS_TYPES.has(data.type)) return ''

  // Unified Gateway 格式: { content: "..." }
  if (data.content) return data.content

  // Agent /api/chat 格式: { event: "text", payload: "..." }
  if (data.event === 'text' && data.payload) return data.payload

  // Partner /api/partner/chat 格式: { type: "generating", content: "..." }
  if (data.type === 'generating' && data.content) return data.content

  // DirectLLM 格式: { type: "caption", content: "..." }
  if (data.type === 'caption' && data.content) return data.content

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
 *
 * 只发真实可得的上下文：
 * - env 里的 userId/groupId/enterpriseId 是旧 CHATAPI 通道的身份三元组。
 *   direct_llm 的 Env 把它们按 int 校验，拿不到就别发 —— 填 123/456/789
 *   （当年 demo 环境的固定值）等于拿着假身份去查真实的用户技能接口，
 *   还会让会话落库时挂上一个不存在的 user_id。
 * - model_name 不在前端钉死。留空时 direct_llm 用 llm_configs 里 is_default=1
 *   的那套配置，避免前端写死一个后端已经不认的模型名。
 */
export function chatWithUnified(conversationId, message, env = {}, options = {}) {
  const payload = {
    conversation_id: conversationId,
    user_chats: [{ role: 'user', content: message }],
    env: { ...env },
    // agent_data 必填 — direct_llm 直接取 agent_data.temperature 传 float()，
    // 缺字段会 500。llm_name 缺失时后端回落到默认 LLM 配置。
    agent_data: {
      role_name: options.roleName || 'Assistant',
      role_settings: options.roleSettings || '你是一个有帮助的助手',
      model_type: options.modelType || '1',
      temperature: options.temperature || '0.7',
    },
  }

  if (options.modelName) {
    payload.agent_data.model_name = options.modelName
  }

  if (options.agentId) {
    payload.agent_id = Number(options.agentId)
  }

  // 只有真的选了技能才带技能信息。之前这里无条件塞一个叫 demo-echo 的技能 ——
  // 它在任何地方都不存在，却让请求看起来"带着技能"。
  if (options.skillName) {
    payload.at_general_skill_info = { name: options.skillName, version_type: 2 }
    payload.general_skills_info = [{
      name: options.skillName,
      name_cn: options.skillName,
      owner_type: 1,
      owner_id: '0',
      version_type: 2,
    }]
  }

  return streamSSE(`${API_BASE.UNIFIED}/api/v1/chat`, payload, options)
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
 *
 * <p>只探生产环境真实部署的服务：gateway(:9998) 和 DirectLLM(:7998)。
 * Agent Gateway(:8081) 生产没有部署，探它只会得到一个假绿灯。
 */
export async function checkHealth(service = 'UNIFIED') {
  const endpoints = {
    UNIFIED: `${API_BASE.UNIFIED}/health`,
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
  const [unified, directllm] = await Promise.all([
    checkHealth('UNIFIED'),
    checkHealth('DIRECTLLM'),
  ])
  return { unified, directllm }
}
