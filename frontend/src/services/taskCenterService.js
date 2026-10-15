import { request } from './capabilityService'
import { buildBusinessDeliverablesQuery } from './taskCenterQuery'

export { buildBusinessDeliverablesQuery }

export function getTaskCenterTask(id) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}`)
}

export async function listTaskCenterTasks() {
  const data = await request('/api/v1/tasks?page=1&pageSize=100')
  return Array.isArray(data) ? data : data.items || []
}

export function listTaskRuns(id) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs`)
}

export function getTaskRunDetail(taskId, runId) {
  return request(`/api/v1/tasks/${encodeURIComponent(taskId)}/runs/${encodeURIComponent(runId)}`)
}

export function listBusinessDeliverables(filters = {}) {
  return request(buildBusinessDeliverablesQuery(filters))
}

export function createTask(payload) {
  return request('/api/v1/tasks', { method: 'POST', body: JSON.stringify(payload) })
}

export function runTask(id) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs`, { method: 'POST' })
}

export function retryTask(id, runId) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs/${encodeURIComponent(runId)}/retry`, { method: 'POST' })
}

export function cancelTaskRun(id, runId) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs/${encodeURIComponent(runId)}/cancel`, { method: 'POST' })
}

export function decideReview(id, runId, approved, reason = '') {
  const path = approved ? 'approve' : 'reject'
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs/${encodeURIComponent(runId)}/review/${path}`, {
    method: 'POST',
    ...(approved ? {} : { body: JSON.stringify({ reason }) }),
  })
}
