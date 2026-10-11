async function request(path, options = {}) {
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
