import { request } from './capabilityService'

export async function listModels() {
  const data = await request('/api/v1/models?page=1&pageSize=100')
  return Array.isArray(data) ? data : data.items || []
}

export function createModel(payload) {
  return request('/api/v1/models', { method: 'POST', body: JSON.stringify(payload) })
}
