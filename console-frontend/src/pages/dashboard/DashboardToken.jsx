import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { NotConnected } from '../../components/common/NotConnected'

const TITLE = '💰 Token 分析'
const DESC = 'Token 消耗按 vendor / 按 agent 拆分,以及时序曲线'

function fmtTokens(n) {
  if (n == null) return '—'
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)} M`
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)} K`
  return String(n)
}

function TimeseriesChart({ buckets = [] }) {
  const max = Math.max(1, ...buckets.map(b => Number(b.tokens) || 0))
  if (buckets.length === 0) {
    return (
      <div className="mt-6">
        <NotConnected reason="gateway token 聚合端点不可用" />
      </div>
    )
  }
  return (
    <div className="flex items-end gap-1 h-40 mt-2">
      {buckets.map((b, i) => {
        const h = Math.max(2, ((Number(b.tokens) || 0) / max) * 100)
        const ts = b.timestamp ? new Date(b.timestamp) : null
        const dayLabel = ts ? `${ts.getMonth() + 1}/${ts.getDate()}` : '?'
        return (
          <div key={i} className="flex-1 flex flex-col items-center justify-end"
               title={ts ? `${ts.toLocaleString()} — ${b.tokens} tokens` : String(b.tokens)}>
            <div className="w-full bg-gradient-to-t from-violet-500 to-fuchsia-300 rounded-t"
                 style={{ height: `${h}%` }} />
            {i % 4 === 0 && (
              <div className="text-[10px] text-slate-400 mt-1">{dayLabel}</div>
            )}
          </div>
        )
      })}
    </div>
  )
}

function DistributionTable({ title, icon, data = {}, unknownLabel }) {
  const entries = Object.entries(data || {})
  const total = entries.reduce((sum, [, v]) => sum + (Number(v) || 0), 0)
  const max = Math.max(1, ...entries.map(([, v]) => Number(v) || 0))

  return (
    <div className="bg-white rounded-xl border border-slate-200 p-5">
      <div className="flex items-center gap-2 mb-3">
        <i className={`${icon} text-slate-500`} />
        <span className="text-base font-bold text-slate-800">{title}</span>
        <span className="ml-auto text-xs text-slate-500">共 {fmtTokens(total)} tokens</span>
      </div>
      {entries.length === 0 ? (
        <div className="text-xs text-slate-400 py-4 text-center">无数据</div>
      ) : (
        <div className="space-y-2">
          {entries
            .sort(([, a], [, b]) => Number(b) - Number(a))
            .map(([k, v]) => {
              const pct = ((Number(v) || 0) / max) * 100
              const pctTotal = total > 0 ? ((Number(v) || 0) / total) * 100 : 0
              const label = k === '(unknown)' ? unknownLabel : k
              return (
                <div key={k}>
                  <div className="flex items-center justify-between text-xs text-slate-600 mb-1">
                    <span className="font-mono">{label}</span>
                    <span>{fmtTokens(v)} <span className="text-slate-400">({pctTotal.toFixed(1)}%)</span></span>
                  </div>
                  <div className="w-full h-1.5 bg-slate-100 rounded overflow-hidden">
                    <div className="h-full bg-gradient-to-r from-brand-500 to-orange-400"
                         style={{ width: `${pct}%` }} />
                  </div>
                </div>
              )
            })}
        </div>
      )}
    </div>
  )
}

export default function DashboardToken() {
  const { data, loading, error, reload } = useApi('/api/v1/dashboard/token')

  const unavailable = data?.dataSource === 'UNAVAILABLE'
  const connected = data?.dataSource === 'REAL'

  const totalCards = data && (
    <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <div className="text-sm text-slate-500">总 Token</div>
        <div className="text-3xl font-bold text-slate-800 mt-1">{fmtTokens(data.totalTokens)}</div>
        <div className="text-xs text-slate-400 mt-2">
          {data.totalTokens == null
            ? '未接入'
            : data.promptTokens == null
              ? '全部模型上报的总用量'
              : 'Prompt + Completion'}
        </div>
      </div>
      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <div className="text-sm text-slate-500">Prompt Token</div>
        {data.promptTokens == null ? (
          <div className="mt-2">
            <NotConnected
              inline
              reason="模型只上报总 token 数，没有 prompt / completion 拆分"
            />
          </div>
        ) : (
          <>
            <div className="text-3xl font-bold text-slate-800 mt-1">{fmtTokens(data.promptTokens)}</div>
            <div className="text-xs text-slate-400 mt-2">
              {data.totalTokens > 0
                ? `${((data.promptTokens / data.totalTokens) * 100).toFixed(1)}%`
                : '—'} of total
            </div>
          </>
        )}
      </div>
      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <div className="text-sm text-slate-500">Completion Token</div>
        {data.completionTokens == null ? (
          <div className="mt-2">
            <NotConnected
              inline
              reason="模型只上报总 token 数，没有 prompt / completion 拆分"
            />
          </div>
        ) : (
          <>
            <div className="text-3xl font-bold text-slate-800 mt-1">{fmtTokens(data.completionTokens)}</div>
            <div className="text-xs text-slate-400 mt-2">
              {data.totalTokens > 0
                ? `${((data.completionTokens / data.totalTokens) * 100).toFixed(1)}%`
                : '—'} of total
            </div>
          </>
        )}
      </div>
    </div>
  )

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
              gateway 的 token 聚合端点当前不可用 —— 数字显示「未接入」，不是 0。
            </div>
          )}
          {connected && data.totalTokens === 0 && (
            <div className="px-4 py-3 rounded-lg border border-slate-200 bg-slate-50 text-sm text-slate-600">
              <i className="fa-solid fa-circle-info mr-2" />
              数据源已接入，但当前窗口内还没有聊天产生过 token 上报 —— 这里的 0 是真实的 0。
            </div>
          )}

          {totalCards}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <DistributionTable title="按 agent" icon="fa-solid fa-robot"
                               unknownLabel="未绑定 Agent"
                               data={data.byAgent || {}} />
            <DistributionTable title="按 vendor" icon="fa-solid fa-microchip"
                               unknownLabel="未知厂商"
                               data={data.byVendor || {}} />
          </div>
          <div className="bg-white rounded-xl border border-slate-200 p-5">
            <div className="flex items-center justify-between">
              <div>
                <div className="text-base font-bold text-slate-800">⏱ 时序曲线</div>
                <div className="text-xs text-slate-400 mt-0.5">每个 bucket 的 tokens 累计</div>
              </div>
              <div className="text-xs text-slate-500">共 {(data.timeseries || []).length} 个 bucket</div>
            </div>
            <TimeseriesChart buckets={data.timeseries || []} />
          </div>
        </>
      )}

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>/api/v1/dashboard/token</code> ← gateway
        <code>/api/v1/dashboard/token</code>(对 <code>token_usage</code> 表的真实聚合,
        由网关在每次 chat 流结束时按 end 帧的 token 计数落库)。
      </div>
    </div>
  )
}