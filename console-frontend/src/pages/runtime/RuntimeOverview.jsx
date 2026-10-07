import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '🚀 执行总览'
const DESC = '实时运行状态监控 — 实例 / QPS / 错误率 / 延迟 / 依赖健康'

function MetricCard({ icon, label, value, hint, tone }) {
  const toneCls = tone === 'bad'
    ? 'text-red-600'
    : tone === 'warn'
    ? 'text-amber-600'
    : 'text-slate-800'
  return (
    <div className="bg-white rounded-xl border border-slate-200 p-4">
      <div className="flex items-center gap-2 text-slate-500 text-xs uppercase">
        <i className={`${icon} text-base`} />
        <span>{label}</span>
      </div>
      <div className={`mt-2 text-2xl font-bold ${toneCls}`}>{value}</div>
      {hint && <div className="mt-1 text-xs text-slate-400">{hint}</div>}
    </div>
  )
}

function HealthRow({ check }) {
  const statusCls = {
    UP:       'bg-emerald-50 text-emerald-700 border-emerald-100',
    DOWN:     'bg-red-50 text-red-700 border-red-100',
    DEGRADED: 'bg-amber-50 text-amber-700 border-amber-100',
  }
  const cls = statusCls[check.status] || statusCls.UP
  return (
    <div className="flex items-center justify-between py-2.5 border-b border-slate-100 last:border-0">
      <div className="flex items-center gap-3">
        <i className="fa-solid fa-circle text-emerald-500 text-xs" />
        <span className="font-mono text-sm text-slate-800">{check.name}</span>
        {check.detail && <span className="text-xs text-slate-400">— {check.detail}</span>}
      </div>
      <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>
        {check.status || 'UNKNOWN'}
      </span>
    </div>
  )
}

export default function RuntimeOverview() {
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get('/api/v1/runtime/overview')
      setData(r)
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const fmtPct = (n) => `${(n * 100).toFixed(2)}%`
  const fmtMs = (n) => `${n} ms`
  const fmtCount = (n) => {
    if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)} M`
    if (n >= 1_000) return `${(n / 1_000).toFixed(1)} K`
    return String(n)
  }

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
            <MetricCard
              icon="fa-solid fa-server"
              label="实例"
              value={`${data.instanceOnline} / ${data.instanceTotal}`}
              hint="在线 / 总数"
            />
            <MetricCard
              icon="fa-solid fa-bolt"
              label="QPS"
              value={data.qps?.toFixed(1) ?? '—'}
              hint="近 1 分钟"
            />
            <MetricCard
              icon="fa-solid fa-triangle-exclamation"
              label="错误率"
              value={fmtPct(data.errorRate ?? 0)}
              tone={(data.errorRate ?? 0) > 0.05 ? 'bad' : (data.errorRate ?? 0) > 0.01 ? 'warn' : 'ok'}
              hint=">5% 红色,>1% 黄色"
            />
            <MetricCard
              icon="fa-solid fa-chart-line"
              label="P95 延迟"
              value={fmtMs(data.p95LatencyMs ?? 0)}
              tone={(data.p95LatencyMs ?? 0) > 1000 ? 'bad' : (data.p95LatencyMs ?? 0) > 500 ? 'warn' : 'ok'}
              hint={`P99 ${fmtMs(data.p99LatencyMs ?? 0)}`}
            />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div className="bg-white rounded-xl border border-slate-200 p-4">
              <div className="flex items-center gap-2 text-slate-500 text-xs uppercase mb-2">
                <i className="fa-solid fa-arrow-trend-up" />
                <span>24h 请求量</span>
              </div>
              <div className="text-2xl font-bold text-slate-800">
                {fmtCount(data.requestCount24h ?? 0)}
              </div>
              <div className="text-xs text-slate-400 mt-1">含全部 gateway 入口 (chat/admin/api)</div>
            </div>
            <div className="bg-white rounded-xl border border-slate-200 p-4">
              <div className="flex items-center gap-2 text-slate-500 text-xs uppercase mb-2">
                <i className="fa-solid fa-heart-pulse" />
                <span>依赖健康</span>
              </div>
              {(data.checks || []).length === 0 ? (
                <div className="text-xs text-slate-400 py-2">无健康检查数据</div>
              ) : (
                (data.checks || []).map((c, i) => <HealthRow key={i} check={c} />)
              )}
            </div>
          </div>
        </>
      )}

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>/api/v1/runtime/overview</code>。
        数字字段当前为 stub,接 Prometheus 后替换为真实指标。
      </div>
    </div>
  )
}