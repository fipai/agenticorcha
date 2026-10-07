import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'

const TITLE = '📊 平台指标'
const DESC = '查看平台整体运营数据'

function Kpi({ label, value, hint, tone = 'brand' }) {
  const tones = {
    brand: 'from-brand-500 to-orange-400 text-white',
    slate: 'from-slate-700 to-slate-500 text-white',
    red:   'from-red-500 to-rose-400 text-white',
    green: 'from-emerald-500 to-teal-400 text-white',
  }
  return (
    <div className={`rounded-xl p-5 bg-gradient-to-br ${tones[tone]} shadow-sm`}>
      <div className="text-sm opacity-80">{label}</div>
      <div className="text-3xl font-bold mt-1">{value}</div>
      {hint && <div className="text-xs opacity-70 mt-2">{hint}</div>}
    </div>
  )
}

function StatusBadge({ status }) {
  const map = {
    RUNNING:  'bg-emerald-50 text-emerald-700 border-emerald-100',
    PAUSED:   'bg-amber-50 text-amber-700 border-amber-100',
    OFFLINE:  'bg-slate-100 text-slate-500 border-slate-200',
    PENDING:  'bg-sky-50 text-sky-700 border-sky-100',
    DRAFT:    'bg-slate-50 text-slate-500 border-slate-200',
  }
  const cls = map[status] || map.PENDING
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{status || 'UNKNOWN'}</span>
}

function TokenChart({ buckets = [] }) {
  const max = Math.max(1, ...buckets.map(b => Number(b.tokens) || 0))
  return (
    <div className="flex items-end gap-2 h-40">
      {buckets.map((b, i) => {
        const h = Math.max(2, (Number(b.tokens) / max) * 100)
        const d = String(b.date || '').slice(5)
        return (
          <div key={i} className="flex-1 flex flex-col items-center gap-1">
            <div className="w-full bg-slate-100 rounded-t relative" style={{ height: '140px' }}>
              <div
                className="absolute bottom-0 left-0 right-0 bg-gradient-to-t from-brand-500 to-orange-300 rounded-t transition-all"
                style={{ height: `${h}%` }}
                title={`${b.date}: ${b.tokens} tokens`}
              />
            </div>
            <div className="text-[10px] text-slate-400">{d}</div>
          </div>
        )
      })}
      {buckets.length === 0 && <div className="text-slate-400 text-sm py-10 mx-auto">暂无数据</div>}
    </div>
  )
}

export default function DashboardOverview() {
  const { data, loading, error, reload } = useApi('/api/v1/dashboard/overview')

  return (
    <div className="max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={reload} title="刷新"
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      {error ? (
        <ErrorState error={`加载失败:${error}`} onRetry={reload} />
      ) : loading || !data ? (
        <Loading label="加载中…" className="bg-white rounded-xl border border-slate-200 px-6 py-12" />
      ) : (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <Kpi label="智能体总数"  value={data.agentTotal}       hint="租户内可见" />
            <Kpi label="今日调用"    value={data.todayInvocations} hint="近 24h" />
            <Kpi label="错误数(24h)" value={data.errorCount24h}    tone="red" hint="5xx + 业务异常" />
            <Kpi label="Token 总量"  value={(data.tokenUsage7d || []).reduce((s, b) => s + (Number(b.tokens) || 0), 0).toLocaleString()} tone="slate" hint="近 7 天累计" />
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-5">
            <div className="flex items-center justify-between mb-4">
              <div>
                <div className="text-sm font-semibold text-slate-800">Token 用量趋势</div>
                <div className="text-xs text-slate-500 mt-0.5">近 7 天</div>
              </div>
            </div>
            <TokenChart buckets={data.tokenUsage7d || []} />
          </div>

          <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
            <div className="px-5 py-3 border-b border-slate-100 flex items-center justify-between">
              <div className="text-sm font-semibold text-slate-800">最近活跃智能体</div>
              <a href="/admin/builder/agents" className="text-xs text-brand-600 hover:underline">查看全部 →</a>
            </div>
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
                <tr>
                  <th className="text-left px-5 py-2 font-medium">名称</th>
                  <th className="text-left px-5 py-2 font-medium">描述</th>
                  <th className="text-left px-5 py-2 font-medium">状态</th>
                  <th className="text-left px-5 py-2 font-medium">更新时间</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {(data.recentAgents || []).map(a => (
                  <tr key={a.id} className="hover:bg-slate-50">
                    <td className="px-5 py-3 font-medium text-slate-800">{a.name}</td>
                    <td className="px-5 py-3 text-slate-500 truncate max-w-md">{a.description}</td>
                    <td className="px-5 py-3"><StatusBadge status={a.status} /></td>
                    <td className="px-5 py-3 text-slate-500 text-xs">{(a.updatedAt || '').replace('T', ' ').slice(0, 16)}</td>
                  </tr>
                ))}
                {(data.recentAgents || []).length === 0 && (
                  <tr><td colSpan="4" className="px-5 py-8 text-center text-slate-400">暂无智能体</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}