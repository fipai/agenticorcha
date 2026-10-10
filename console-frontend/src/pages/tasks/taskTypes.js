export const TASK_TYPES = [
  ['GENERATION', '生成任务'],
  ['EXECUTION', '执行任务'],
  ['ANALYSIS', '分析任务'],
  ['REVIEW', '审核任务'],
  ['SYNC', '同步任务'],
  ['MONITORING', '监控任务'],
]

export const DELIVERABLE_TYPES = [
  ['REPORT', '报告'],
  ['DOCUMENT', '文档'],
  ['DATASET', '数据集'],
  ['METRIC', '指标'],
  ['APPLICATION', '应用'],
  ['API_RESPONSE', 'API 返回结果'],
]

export const STATUS_LABELS = {
  DRAFT: '草稿', ENABLED: '已启用', PENDING: '待执行', RUNNING: '执行中',
  SUCCEEDED: '已完成', PARTIAL_SUCCESS: '部分成功', FAILED: '失败',
  TIMED_OUT: '超时', CANCELED: '已取消', WAITING_REVIEW: '待审核',
}

export function labelOf(items, value) {
  return items.find(([key]) => key === value)?.[1] || value || '-'
}
