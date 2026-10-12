import { request } from './capabilityService'

export async function listAuditLogs({ action = '' } = {}) {
  const params = new URLSearchParams({ page: '1', pageSize: '100' })
  if (action) params.set('action', action)
  return request(`/api/v1/audit/logs?${params.toString()}`)
}
