import { cn } from '../../utils/cn'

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
      <div className="font-semibold text-sm">{agent.name}</div>
      <div className="text-xs text-slate-500 mt-0.5">{agent.description || agent.desc || '暂无描述'}</div>
      {showStatus && (
        <span
          className={cn(
            'inline-block text-xs mt-2 px-2 py-0.5 rounded-full font-medium',
            statusStyles[agent.status] || statusStyles.offline
          )}
        >
          {statusLabels[agent.status] || statusLabels.offline}
        </span>
      )}
    </div>
  )
}

export default AgentCard
