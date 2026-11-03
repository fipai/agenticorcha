import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { NotConnected } from '../../components/common/NotConnected'

const TITLE = '🚀 执行总览'
const DESC = '实时运行状态监控 — 执行队列 / 错误率 / 依赖健康'

function MetricCard({ icon, label, value, hint, tone, notConnected }) {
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
      {notConnected && (
        <div className="mt-1">
          <NotConnected inline reason={notConnected} />
        </div>
      )}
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
  const { data, loading, error, reload } = useApi('/api/v1/runtime/overview', [])

  // null = 未接入（没有数据源）；0 = 真实的 0。两者不能混。
  const fmtPct = (n) => (n == null ? '未接入' : `${(n * 100).toFixed(2)}%`)
  const fmtCount = (n) => {
    if (n == null) return '未接入'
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
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <MetricCard
              icon="fa-solid fa-play"
              label="运行中"
              value={data.running == null ? '未接入' : data.running}
              hint="状态 RUNNING 的执行"
            />
            <MetricCard
              icon="fa-solid fa-hourglass-half"
              label="排队中"
              value={data.queued == null ? '未接入' : data.queued}
              hint="状态 PENDING 的执行"
            />
            <MetricCard
              icon="fa-solid fa-circle-check"
              label="今日成功"
              value={data.completedToday == null ? '未接入' : data.completedToday}
              hint="今日(UTC)终态成功"
            />
            <MetricCard
              icon="fa-solid fa-percent"
              label="成功率"
              value={fmtPct(data.successRate)}
              tone={data.successRate != null && data.successRate < 0.9 ? 'warn' : 'ok'}
              notConnected={data.successRate == null ? '租户内还没有终态执行记录' : null}
              hint="成功 / (成功 + 失败)"
            />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <MetricCard
              icon="fa-solid fa-arrow-trend-up"
              label="24h 请求量"
              value={fmtCount(data.requestCount24h)}
              hint="近 24h 内创建的执行数"
            />
            <MetricCard
              icon="fa-solid fa-triangle-exclamation"
              label="错误率"
              value={fmtPct(data.errorRate)}
              tone={data.errorRate != null && data.errorRate > 0.05 ? 'bad'
                : data.errorRate != null && data.errorRate > 0.01 ? 'warn' : 'ok'}
              notConnected={data.errorRate == null ? '租户内还没有终态执行记录' : null}
              hint="失败 / (成功 + 失败)"
            />
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-5">
            <div className="text-sm font-semibold text-slate-800 mb-3">基础设施指标</div>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <MetricCard
                icon="fa-solid fa-server"
                label="实例"
                value={data.instanceTotal == null ? '未接入' : `${data.instanceOnline ?? '—'} / ${data.instanceTotal}`}
                notConnected={data.instanceTotal == null ? '平台没有实例注册表' : null}
                hint="在线 / 总数"
              />
              <MetricCard
                icon="fa-solid fa-bolt"
                label="QPS"
                value={data.qps == null ? '未接入' : data.qps.toFixed(1)}
                notConnected={data.qps == null ? '平台没有网关侧的 QPS 采样点' : null}
                hint="近 1 分钟"
              />
              <MetricCard
                icon="fa-solid fa-chart-line"
                label="P95 / P99 延迟"
                value={data.p95LatencyMs == null ? '未接入' : `${data.p95LatencyMs} ms`}
                notConnected={data.p95LatencyMs == null ? '平台没有网关侧的延迟采样点' : null}
                hint={data.p99LatencyMs == null ? 'P99 未接入' : `P99 ${data.p99LatencyMs} ms`}
              />
            </div>
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-4">
            <div className="flex items-center gap-2 text-slate-500 text-xs uppercase mb-2">
              <i className="fa-solid fa-heart-pulse" />
              <span>依赖健康</span>
            </div>
            {(data.checks || []).length === 0 ? (
              <div className="text-xs text-slate-400 py-2">
                未接入 —— 平台还没有依赖探活数据源
              </div>
            ) : (
              (data.checks || []).map((c, i) => <HealthRow key={i} check={c} />)
            )}
          </div>
        </>
      )}

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>/api/v1/runtime/overview</code> ← Console PG
        <code>task_runs</code> 表(租户内真实执行记录)。
        实例数 / QPS / P95 / P99 / 依赖健康目前没有数据源,显示「未接入」。
      </div>
    </div>
  )
}
