import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '📈 业务分析'
const DESC = 'DAU / 7日留存 / 转化率 / 30日调用曲线 — 直连 gateway 分析'

function Kpi({ label, value, hint, tone = 'brand' }) {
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

function TimeseriesChart({ buckets = [] }) {
  const max = Math.max(1, ...buckets.map(b => Number(b.tokens) || 0))
  return (
    <div className="flex items-end gap-1 h-40 mt-2">
      {buckets.map((b, i) => {
        const h = Math.max(2, ((Number(b.tokens) || 0) / max) * 100)
        const ts = b.timestamp ? new Date(b.timestamp) : null
        const dayLabel = ts ? `${ts.getMonth() + 1}/${ts.getDate()}` : '?'
        return (
          <div key={i} className="flex-1 flex flex-col items-center justify-end"
               title={ts ? `${ts.toLocaleDateString()} — ${b.tokens}` : String(b.tokens)}>
            <div className="w-full bg-gradient-to-t from-brand-500 to-orange-300 rounded-t"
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
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get('/api/v1/dashboard/analytics')
      setData(r)
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={load} title="刷新"
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      {error ? (
        <div className="bg-white rounded-xl border border-slate-200 px-6 py-8 text-center text-red-600 text-sm">
          加载失败:{error}
        </div>
      ) : loading || !data ? (
        <div className="bg-white rounded-xl border border-slate-200 px-6 py-12 text-center text-slate-400 text-sm">
          加载中…
        </div>
      ) : (
        <>
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <Kpi label="DAU (日活)"      value={fmtCount(data.dau)}              tone="brand" />
            <Kpi label="7日留存率"        value={fmtPct(data.retentionRate7d)}    tone="green" />
            <Kpi label="转化率"           value={fmtPct(data.conversionRate)}          tone="violet" />
            <Kpi label="累计调用量"       value={fmtCount(data.totalInvocations)} tone="slate" />
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-5">
            <div className="flex items-center justify-between">
              <div>
                <div className="text-base font-bold text-slate-800">📊 30 日调用曲线</div>
                <div className="text-xs text-slate-400 mt-0.5">每日 gateway 调用次数 (按 tokens 字段渲染)</div>
              </div>
              <div className="text-xs text-slate-500">共 {(data.timeseries || []).length} 个 bucket</div>
            </div>
            <TimeseriesChart buckets={data.timeseries || []} />
          </div>
        </>
      )}

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>/api/v1/dashboard/analytics</code>。
        真实数字接 fip 分析端点后填入。
      </div>
    </div>
  )
}