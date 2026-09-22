import clsx from 'clsx'

/**
 * 占位页面 — Console 26 个路由的最小可访问版本.
 *
 * 真实页面按优先级后续填充:
 *  P0 (M2 主流程): DashboardOverview, AgentsList, AgentCreate
 *  P1 (有 mock 数据): Triggers, Workflows, Versions
 *  P2 (待 BFF 接入): Memory, Optimize, Audit
 *  其余走本组件 — 显示标题/描述 + TODO 提示即可,保证导航通畅.
 */
export default function PlaceholderPage({ title = '页面', desc = '', children, className }) {
  return (
    <div className={clsx('max-w-5xl', className)}>
      <h1 className="text-xl font-bold mb-1">{title}</h1>
      {desc && <p className="text-slate-500 text-sm mb-6">{desc}</p>}
      {children || (
        <div className="border-2 border-dashed border-slate-200 rounded-xl p-8 text-center text-slate-400 bg-slate-50">
          <div className="text-4xl mb-2 text-slate-300">
            <i className="fa-regular fa-rectangle-list" />
          </div>
          <div className="text-sm">页面迁移中 — M2 阶段先通路由,真实数据后续接入</div>
        </div>
      )}
    </div>
  )
}
