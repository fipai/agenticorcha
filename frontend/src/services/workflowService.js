import { request } from './capabilityService'
import { CONTROL_API } from './backend.js'

export async function listWorkflows() {
  const data = await request(`${CONTROL_API}/workflows?page=1&pageSize=100`)
  return Array.isArray(data) ? data : data.items || []
}

export function getWorkflow(id) {
  return request(`${CONTROL_API}/workflows/${encodeURIComponent(id)}`)
}

export function createWorkflow(payload) {
  return request(`${CONTROL_API}/workflows`, { method: 'POST', body: JSON.stringify(payload) })
}

export function updateWorkflow(id, payload) {
  return request(`${CONTROL_API}/workflows/${encodeURIComponent(id)}`, { method: 'PUT', body: JSON.stringify(payload) })
}
