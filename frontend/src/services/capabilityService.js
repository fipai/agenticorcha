export async function request(path, options = {}) {
  const response = await fetch(path, {
    credentials: 'include',
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options,
  })

  if (!response.ok) {
    let message = `HTTP ${response.status}`
    try {
      const body = await response.json()
      message = body.message || body.error || message
    } catch {}
    throw new Error(message)
  }
  return response.json()
}

export async function listManagedAgents() {
  const data = await request('/api/v1/agents?page=1&pageSize=100')
  return Array.isArray(data) ? data : data.items || []
}

export async function createManagedAgent(payload) {
  return request('/api/v1/agents', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export function getManagedAgentConfig(id) {
  return request(`/api/v1/agents/${encodeURIComponent(id)}/config`)
}

export function updateManagedAgentConfig(id, payload) {
  return request(`/api/v1/agents/${encodeURIComponent(id)}/config`, { method: 'PUT', body: JSON.stringify(payload) })
}

export function publishManagedAgent(id) {
  return request(`/api/v1/agents/${encodeURIComponent(id)}/publish`, { method: 'POST' })
}

export async function listManagedSkills() {
  const data = await request('/api/v1/skills?page=1&pageSize=100')
  return Array.isArray(data) ? data : data.items || []
}

export async function createManagedSkill(payload) {
  return request('/api/v1/skills', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateManagedSkill(id, payload) {
  return request(`/api/v1/skills/${encodeURIComponent(id)}`, { method: 'PUT', body: JSON.stringify(payload) })
}

export async function listManagedResources(type) {
  const data = await request(`/api/v1/resources?type=${encodeURIComponent(type)}`)
  return Array.isArray(data) ? data : data.items || []
}

export async function createManagedResource(payload) {
  return request('/api/v1/resources', { method: 'POST', body: JSON.stringify(payload) })
}
