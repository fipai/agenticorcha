import { request } from './capabilityService'
import { CONTROL_API } from './backend.js'

export async function listModels() {
  const data = await request(`${CONTROL_API}/models?page=1&pageSize=100`)
  return Array.isArray(data) ? data : data.items || []
}

export function createModel(payload) {
  return request(`${CONTROL_API}/models`, { method: 'POST', body: JSON.stringify(payload) })
}
