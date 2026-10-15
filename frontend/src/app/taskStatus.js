export function latestExecutionStatus(task) {
  const latestRunStatus = Array.isArray(task?.recentRuns) && task.recentRuns.length
    ? task.recentRuns[0].status
    : ''
  return String(latestRunStatus || task?.status || '').toUpperCase()
}

export function normalizeExecutionStatus(task) {
  const value = latestExecutionStatus(task)
  if (['FAILED', 'ERROR', 'TIMED_OUT', 'CANCELED', '失败', '异常'].includes(value) || value.includes('失败') || value.includes('异常')) return 'failed'
  if (['RUNNING', 'WAITING_REVIEW', '处理中', '执行中', '待审核'].includes(value) || value.includes('处理') || value.includes('执行')) return 'running'
  if (['SUCCEEDED', 'SUCCESS', 'COMPLETED', '通过', '已完成'].includes(value) || value.includes('完成') || value.includes('通过') || value.includes('SUCCESS')) return 'completed'
  return 'pending'
}

export function isWaitingReview(task) {
  if (latestExecutionStatus(task) === 'WAITING_REVIEW' || task?.status === '待审核') return true
  return task?.recentRuns?.some((run) => String(run.status).toUpperCase() === 'WAITING_REVIEW') || false
}
