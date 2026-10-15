import { request } from './capabilityService'

const fallbackInsights = {
  total: 156,
  completed: 128,
  failed: 9,
  humanIntervention: 19,
  deliverables: 143,
  savedHours: null,
  trend: [],
  topTypes: [],
}

export async function getBusinessInsights() {
  const data = await request('/api/v1/tasks?page=1&pageSize=100')
  const tasks = Array.isArray(data) ? data : data.items || []
  const completed = tasks.filter((item) => ['COMPLETED', 'SUCCESS', '已完成'].includes(item.status)).length
  const failed = tasks.filter((item) => ['FAILED', 'ERROR', '失败'].includes(item.status)).length
  const humanIntervention = tasks.filter((item) => ['REVIEW', 'WAITING_REVIEW', '待审核'].includes(item.taskType) || item.type === 'review').length
  const total = tasks.length
  const byType = tasks.reduce((result, item) => {
    const key = item.taskType || item.type || 'OTHER'
    result[key] = (result[key] || 0) + 1
    return result
  }, {})
  const colors = ['bg-brand-500', 'bg-violet-500', 'bg-amber-500', 'bg-emerald-500']
  const topTypes = Object.entries(byType).map(([label, value], index) => ({
    label,
    value: total ? Math.round((value / total) * 100) : 0,
    color: colors[index % colors.length],
  }))
  return { ...fallbackInsights, total, completed, failed, humanIntervention, deliverables: tasks.reduce((sum, item) => sum + (item.deliverables?.length || 0), 0), topTypes }
}

export { fallbackInsights }
