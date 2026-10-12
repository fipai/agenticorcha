import { request } from './capabilityService'

const fallbackInsights = {
  total: 156,
  completed: 128,
  failed: 9,
  humanIntervention: 19,
  deliverables: 143,
  savedHours: 86,
  trend: [58, 64, 61, 72, 78, 82, 86],
  topTypes: [
    { label: '分析任务', value: 42, color: 'bg-brand-500' },
    { label: '内容生成', value: 31, color: 'bg-violet-500' },
    { label: '执行任务', value: 18, color: 'bg-amber-500' },
    { label: '审核任务', value: 9, color: 'bg-emerald-500' },
  ],
}

export async function getBusinessInsights() {
  const data = await request('/api/v1/tasks?page=1&pageSize=100')
  const tasks = Array.isArray(data) ? data : data.items || []
  const completed = tasks.filter((item) => ['COMPLETED', 'SUCCESS', '已完成'].includes(item.status)).length
  const failed = tasks.filter((item) => ['FAILED', 'ERROR', '失败'].includes(item.status)).length
  const humanIntervention = tasks.filter((item) => ['REVIEW', 'WAITING_REVIEW', '待审核'].includes(item.taskType) || item.type === 'review').length
  const total = tasks.length
  return { ...fallbackInsights, total, completed, failed, humanIntervention, deliverables: tasks.reduce((sum, item) => sum + (item.deliverables?.length || 0), 0) }
}

export { fallbackInsights }
