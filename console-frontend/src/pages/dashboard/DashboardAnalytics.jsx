import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { NotConnected } from '../../components/common/NotConnected'

const TITLE = '📈 业务分析'
const DESC = 'DAU / 7日留存 / 转化率 / 30日调用曲线 — 来自 gateway 真实会话消息聚合'

function Kpi({ label, value, hint, tone = 'brand', notConnected }) {
  const tones = {
    brand:  'from-brand-500 to-orange-400 text-white',
    slate:  'from-slate-700 to-slate-500 text-white',
    red:    'from-red-500 to-rose-400 text-white',
    green:  'from-emerald-500 to-teal-400 text-white',
    violet:  'from-violet-500 to-fuchsia-400 text-white',
  }
  return (
    <div className={`rounded-xl p-5 bg-gradient-to-br ${tones[tone] || tones.brand} shadow-sm`}>
      <div className="text-sm opacity-80">{label}</div>
      <div className="text-3xl font-bold mt-1">{value}</div>
      {notConnected && (
        <div className="mt-2 inline-flex items-center gap-1 px-1.5 h-5 text-[10px] rounded bg-white/20 border border-white/30">
          <i className="fa-solid fa-plug-circle-xmark" />
          未接入
        </div>
      )}
      {hint && <div className="text-xs opacity-70 mt-2">{hint}</div>}
    </div>
  )
}

function fmtPct(n) {
  if (n == null) return '—'
  return `${(n * 100).toFixed(2)}%`
}

function fmtCount(n) {
  if (n == null) return '—'
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)} M`
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)} K`
  return String(n)
}

/**
 * 30 日调用曲线。桶字段是 `{date, count}` —— count 为 null 表示那天
 * 没有记录(不是 0 次调用),画成空心柱。
 */
function TimeseriesChart({ buckets = [] }) {
  const max = Math.max(1, ...buckets.map(b => Number(b.count) || 0))
  if (buckets.length === 0) {
    return (
      <div className="mt-6">
        <NotConnected reason="gateway 活跃度聚合不可用" />
      </div>
    )
  }
  return (
    <div className="flex items-end gap-1 h-40 mt-2">
      {buckets.map((b, i) => {
        const value = b.count == null ? null : Number(b.count)
        const empty = value == null || value === 0
        const h = empty ? 2 : Math.max(2, (value / max) * 100)
        const dayLabel = b.date ? String(b.date).slice(5) : '?'
        return (
          <div key={b.date || i} className="flex-1 flex flex-col items-center justify-end"
               title={value == null ? `${dayLabel} — 无记录` : `${dayLabel} — ${value} 次调用`}>
            <div className={`w-full rounded-t ${empty ? 'bg-slate-200' : 'bg-gradient-to-t from-brand-500 to-orange-300'}`}
                 style={{ height: `${h}%` }} />
            {i % 5 === 0 && (
              <div className="text-[10px] text-slate-400 mt-1">{dayLabel}</div>
            )}
          </div>
        )
      })}
    </div>
  )
}

export default function DashboardAnalytics() {
  const { data, loading, error, reload } = useApi('/api/v1/dashboard/analytics')

  const unavailable = data?.dataSource === 'UNAVAILABLE'

  return (
    <div className="max-w-6xl space-y-4">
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
          {unavailable && (
            <div className="px-4 py-3 rounded-lg border border-amber-200 bg-amber-50 text-sm text-amber-800">
              <i className="fa-solid fa-triangle-exclamation mr-2" />
              gateway 聚合端点当前不可用 —— 下面的数字是「未接入」，不是 0。
            </div>
          )}

          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <Kpi label="DAU (日活)"      value={fmtCount(data.dau)}              tone="brand"
                 notConnected={data.dau == null ? 'gateway 活跃度聚合不可用' : null} />
            <Kpi label="7日留存率"       value={fmtPct(data.retentionRate7d)}    tone="green"
                 notConnected={data.retentionRate7d == null ? '平台没有留存率数据源' : null} />
            <Kpi label="转化率"          value={fmtPct(data.conversionRate)}    tone="violet"
                 notConnected={data.conversionRate == null ? '平台没有转化率数据源' : null} />
            <Kpi label="累计调用量"      value={fmtCount(data.totalInvocations)} tone="slate"
                 notConnected={data.totalInvocations == null ? 'gateway 活跃度聚合不可用' : null} />
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-5">
            <div className="flex items-center justify-between">
              <div>
                <div className="text-base font-bold text-slate-800">📊 30 日调用曲线</div>
                <div className="text-xs text-slate-400 mt-0.5">
                  每日真实调用次数 —— 灰色柱表示当天没有记录
                </div>
              </div>
              <div className="text-xs text-slate-500">共 {(data.timeseries || []).length} 天</div>
            </div>
            <TimeseriesChart buckets={data.timeseries || []} />
          </div>
        </>
      )}

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>/api/v1/dashboard/analytics</code> ← gateway
        <code>/api/v1/dashboard/activity</code>(对真实会话消息的聚合)。
        留存率与转化率目前没有数据源,显示「未接入」。
      </div>
    </div>
  )
}