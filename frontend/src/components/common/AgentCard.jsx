import { cn } from '../../utils/cn'
import DemoDataChip from './DemoDataChip'

function AgentCard({ agent, showStatus = true, onClick }) {
  const statusStyles = {
    active: 'bg-emerald-50 text-emerald-600',
    pending: 'bg-amber-50 text-amber-600',
    offline: 'bg-slate-100 text-slate-500',
  }

  const statusLabels = {
    active: '● 活跃',
    pending: '⏳ 待更新',
    offline: '○ 离线',
  }

  // 后端没给状态就不渲染状态徽章,也不替它编一个"离线"。
  const statusText = agent.status ? (statusLabels[agent.status] || agent.status) : ''

  return (
    <div
      className={cn(
        'bg-white border border-slate-200 rounded-xl p-4 text-center',
        'transition-all duration-150 cursor-pointer',
        'hover:border-primary-border hover:shadow-md hover:-translate-y-0.5'
      )}
      onClick={onClick}
    >
      <div
        className="w-12 h-12 rounded-full flex items-center justify-center mx-auto mb-2 text-xl"
        style={{ backgroundColor: agent.bg, color: agent.color }}
      >
        <i className={`fas ${agent.icon || 'fa-robot'}`} />
      </div>
      <div className="font-semibold text-sm flex items-center justify-center gap-1.5">
        {agent.name}
        {agent.dataSource === 'DEMO' && <DemoDataChip />}
      </div>
      <div className="text-xs text-slate-500 mt-0.5">{agent.description || agent.desc || '暂无描述'}</div>
      {showStatus && statusText && (
        <span
          className={cn(
            'inline-block text-xs mt-2 px-2 py-0.5 rounded-full font-medium',
            statusStyles[agent.status] || 'bg-slate-100 text-slate-500'
          )}
        >
          {statusText}
        </span>
      )}
    </div>
  )
}

export default AgentCard
