import { CONTROL_API } from './backend.js'

export function buildBusinessDeliverablesQuery({ page = 1, pageSize = 20, taskId, type, status, keyword } = {}) {
  const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
  for (const [key, value] of Object.entries({ taskId, type, status, keyword })) {
    if (value !== undefined && value !== null && String(value).trim()) params.set(key, String(value).trim())
  }
  return `${CONTROL_API}/business-deliverables?${params.toString()}`
}
