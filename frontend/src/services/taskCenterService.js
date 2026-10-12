import { request } from './capabilityService'

export function getTaskCenterTask(id) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}`)
}

export function listTaskRuns(id) {
  return request(`/api/v1/tasks/${encodeURIComponent(id)}/runs`)
}
