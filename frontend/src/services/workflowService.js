import { request } from './capabilityService'

export async function listWorkflows() {
  const data = await request('/api/v1/workflows?page=1&pageSize=100')
  return Array.isArray(data) ? data : data.items || []
}

export function getWorkflow(id) {
  return request(`/api/v1/workflows/${encodeURIComponent(id)}`)
}

export function createWorkflow(payload) {
  return request('/api/v1/workflows', { method: 'POST', body: JSON.stringify(payload) })
}

export function updateWorkflow(id, payload) {
  return request(`/api/v1/workflows/${encodeURIComponent(id)}`, { method: 'PUT', body: JSON.stringify(payload) })
}
