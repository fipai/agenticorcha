export const accountCenterUrl =
  import.meta?.env?.VITE_ACCOUNT_CENTER_URL || 'https://home.fipai.cn/account'

export const navigation = [
  {
    key: 'task-center',
    label: '任务中心',
    icon: 'fa-bullseye',
    items: [
      { path: '/tasks', label: '任务看板', icon: 'fa-chart-pie', end: true },
      { path: '/tasks/list', label: '我的任务', icon: 'fa-list-check' },
      { path: '/tasks/reviews', label: '待我审核', icon: 'fa-user-check' },
      { path: '/tasks/templates', label: '任务模板', icon: 'fa-layer-group' },
      { path: '/tasks/triggers', label: '触发与调度', icon: 'fa-clock' },
      { path: '/tasks/workflows', label: '流程编排', icon: 'fa-diagram-project' },
      { path: '/tasks/deliverables', label: '业务交付物', icon: 'fa-file-circle-check' },
      { path: '/', label: '任务工作台', icon: 'fa-comment-dots', end: true },
    ],
  },
  {
    key: 'capabilities',
    label: '能力配置',
    icon: 'fa-puzzle-piece',
    items: [
      { path: '/capabilities/agents', label: '智能体', icon: 'fa-robot' },
      { path: '/capabilities/skills', label: '技能', icon: 'fa-wand-magic-sparkles' },
      { path: '/capabilities/resources', label: '资源', icon: 'fa-database' },
      { path: '/capabilities/models', label: '模型与通道', icon: 'fa-microchip' },
    ],
  },
  {
    key: 'monitoring',
    label: '执行监控',
    icon: 'fa-chart-line',
    items: [
      { path: '/monitor', label: '执行总览', icon: 'fa-gauge-high' },
      { path: '/monitor/runs', label: '运行记录', icon: 'fa-list-ul' },
      { path: '/monitor/alerts', label: '异常与告警', icon: 'fa-triangle-exclamation' },
      { path: '/monitor/insights', label: '业务效果', icon: 'fa-lightbulb' },
      { path: '/monitor/versions', label: '版本与发布', icon: 'fa-code-branch' },
    ],
  },
  {
    key: 'platform',
    label: '平台管理',
    icon: 'fa-sliders',
    items: [
      { path: '/platform/integrations', label: '集成配置', icon: 'fa-plug' },
      { path: '/platform/notifications', label: '通知配置', icon: 'fa-bell' },
      { path: '/platform/audit', label: '业务审计', icon: 'fa-file-shield' },
      { path: accountCenterUrl, label: '账户中心', icon: 'fa-user-shield', external: true },
    ],
  },
]

export const legacyRouteAliases = {
  '/sessions': '/tasks',
  '/artifacts': '/tasks',
  '/notifications': '/tasks/reviews',
}

export function findNavigationItem(pathname) {
  for (const section of navigation) {
    const item = section.items.find((candidate) => {
      if (candidate.external) return false
      if (candidate.end) return pathname === candidate.path
      return pathname === candidate.path || pathname.startsWith(`${candidate.path}/`)
    })
    if (item) return { section, item }
  }
  return null
}
