import { Link } from 'react-router-dom'

const templates = [
  { id: 'sales-report', icon: 'fa-chart-line', color: 'orange', name: '每日销售日报', type: '分析任务', description: '汇总销售数据，生成日报并交付为报告。', trigger: '每天 09:00', deliverable: '报告' },
  { id: 'ticket-classify', icon: 'fa-headset', color: 'blue', name: '客服工单自动分类', type: '执行任务', description: '接收到新工单后自动分类、提取关键信息并分派。', trigger: 'Webhook', deliverable: '数据集' },
  { id: 'inventory-alert', icon: 'fa-boxes-stacked', color: 'amber', name: '库存预警检查', type: '监控任务', description: '定时检查库存指标，发现异常后生成预警结果。', trigger: '每天 08:00', deliverable: '指标' },
  { id: 'review-delivery', icon: 'fa-user-check', color: 'violet', name: '业务交付审核', type: '审核任务', description: '对 Agent 生成的业务交付物进行人工确认和发布。', trigger: '人工触发', deliverable: '应用' },
]

const colorClasses = {
  orange: 'bg-orange-50 text-orange-600',
  blue: 'bg-blue-50 text-blue-600',
  amber: 'bg-amber-50 text-amber-600',
  violet: 'bg-violet-50 text-violet-600',
}

function TaskTemplatesPage() {
  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">任务模板</h1><p className="mt-2 text-sm text-slate-500">选择一个业务场景开始，稍后仍可调整智能体、触发方式和交付物。</p></div><Link to="/tasks/create" className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-white"><i className="fas fa-pen mr-2" />从零创建</Link></div><div className="grid gap-4 md:grid-cols-2">{templates.map((template) => <article key={template.id} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition hover:-translate-y-0.5 hover:border-brand-200 hover:shadow-md"><div className="flex items-start justify-between"><div className={`flex h-11 w-11 items-center justify-center rounded-xl ${colorClasses[template.color]}`}><i className={`fas ${template.icon}`} /></div><span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-500">{template.type}</span></div><h2 className="mt-4 text-lg font-semibold text-slate-800">{template.name}</h2><p className="mt-2 min-h-10 text-sm leading-5 text-slate-500">{template.description}</p><div className="mt-5 grid grid-cols-2 gap-3 border-t border-slate-100 pt-4 text-xs"><div><p className="text-slate-400">触发方式</p><p className="mt-1 font-medium text-slate-600">{template.trigger}</p></div><div><p className="text-slate-400">业务交付物</p><p className="mt-1 font-medium text-slate-600">{template.deliverable}</p></div></div><Link to={`/tasks/create?template=${template.id}`} className="mt-5 inline-flex w-full items-center justify-center rounded-lg bg-slate-900 py-2 text-sm font-medium text-white hover:bg-slate-700">使用此模板 <i className="fas fa-arrow-right ml-2" /></Link></article>)}</div></section>
}

export default TaskTemplatesPage
