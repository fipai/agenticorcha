import { request } from './capabilityService'
import { CONTROL_API } from './backend.js'

export function getRuntimeOverview() {
  return request(`${CONTROL_API}/runtime/overview`)
}

export function listRuntimeLogs({ hours = 24, level = '' } = {}) {
  const params = new URLSearchParams({
    from: new Date(Date.now() - hours * 3600 * 1000).toISOString(),
    to: new Date().toISOString(),
    page: '1',
    pageSize: '100',
  })
  if (level) params.set('level', level)
  return request(`${CONTROL_API}/runtime/logs?${params.toString()}`)
}

export function listRuntimeVersions() {
  return request(`${CONTROL_API}/runtime/versions?page=1&pageSize=100`)
}

export function createRuntimeVersion({ agentId, version, compatibility = 'compatible', active = false }) {
  const params = new URLSearchParams({ agentId, version, compatibility, active: String(active) })
  return request(`${CONTROL_API}/runtime/versions?${params.toString()}`, { method: 'POST' })
}

export function rollbackRuntimeVersion(id) {
  return request(`${CONTROL_API}/runtime/versions/${encodeURIComponent(id)}/rollback`, { method: 'PUT' })
}
