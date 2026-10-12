import { request } from './capabilityService'

export function getRuntimeOverview() {
  return request('/api/v1/runtime/overview')
}

export function listRuntimeLogs({ hours = 24, level = '' } = {}) {
  const params = new URLSearchParams({
    from: new Date(Date.now() - hours * 3600 * 1000).toISOString(),
    to: new Date().toISOString(),
    page: '1',
    pageSize: '100',
  })
  if (level) params.set('level', level)
  return request(`/api/v1/runtime/logs?${params.toString()}`)
}

export function listRuntimeVersions() {
  return request('/api/v1/runtime/versions?page=1&pageSize=100')
}

export function createRuntimeVersion({ agentId, version, compatibility = 'compatible', active = false }) {
  const params = new URLSearchParams({ agentId, version, compatibility, active: String(active) })
  return request(`/api/v1/runtime/versions?${params.toString()}`, { method: 'POST' })
}

export function rollbackRuntimeVersion(id) {
  return request(`/api/v1/runtime/versions/${encodeURIComponent(id)}/rollback`, { method: 'PUT' })
}
