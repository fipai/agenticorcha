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

/**
 * 从一次运行里读出审批门禁的状态。
 *
 * <p>没有开启审批门禁的任务返回 null —— 界面上就不该出现审批相关的字样。
 * 门禁语义是「产出物扣住」：批准前交付物不生效，驳回后这次执行算失败。
 */
export function readApprovalState(run) {
  if (!run) return null
  if (run.status === 'WAITING_APPROVAL') {
    return { state: 'PENDING', label: '待审批', decisionId: run.approvalDecisionId ?? null, caseId: run.approvalCaseId ?? null, submittedAt: run.approvalSubmittedAt ?? null }
  }
  if (run.errorCode === 'APPROVAL_REJECTED') {
    return { state: 'REJECTED', label: '审批驳回', reason: run.errorMessage || '', decisionId: run.approvalDecisionId ?? null }
  }
  if (run.approvalDecisionId && ['SUCCEEDED', 'PARTIAL_SUCCESS'].includes(run.status)) {
    return { state: 'APPROVED', label: '已审批放行', decisionId: run.approvalDecisionId, caseId: run.approvalCaseId ?? null, submittedAt: run.approvalSubmittedAt ?? null }
  }
  return null
}
