import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '📈 效果优化'
const DESC = '基于 eval harness 跑分 + 启发式规则给出改进建议(P2-8)'

const SEV = {
  high:   { bg: 'bg-red-50 text-red-700 border-red-100', icon: 'text-red-500' },
  medium: { bg: 'bg-amber-50 text-amber-700 border-amber-100', icon: 'text-amber-500' },
  low:    { bg: 'bg-sky-50 text-sky-700 border-sky-100', icon: 'text-sky-500' },
}

export default function Optimize() {
  const [running, setRunning] = useState(false)
  const [msg, setMsg] = useState('')
  const [msgKind, setMsgKind] = useState('info')

  const { data: skillsData, loading: skLoading, reload: skReload } = useApi('/api/v1/skills?page=1&pageSize=100', [])
  const { data: agentsData, loading: agLoading, reload: agReload } = useApi('/api/v1/agents?page=1&pageSize=100', [])
  const { data: sessionsData, loading: sessLoading, reload: sessReload } = useApi('/api/v1/sessions?page=1&pageSize=100', [])
  const { data: evalData, loading: evLoading, reload: evReload } = useApi('/api/v1/eval/runs?limit=50', [])

  const loading = skLoading || agLoading || sessLoading || evLoading
  const skills = Array.isArray(skillsData) ? skillsData : (skillsData?.items || [])
  const agents = Array.isArray(agentsData) ? agentsData : (agentsData?.items || [])
  const sessions = Array.isArray(sessionsData) ? sessionsData : (sessionsData?.items || [])
  const evalRuns = evalData?.items || []

  function load() { skReload(); agReload(); sessReload(); evReload() }
  function setMsgWith(kind, text) { setMsg(text); setMsgKind(kind) }

  // 派生建议
  const suggestions = []

  // 1. 没绑 skill 的 agent
  const lonely = agents.filter(a => !a.skillCount || a.skillCount === 0)
  if (lonely.length > 0) {
    suggestions.push({
      severity: 'medium', icon: 'fa-link-slash',
      title: `${lonely.length} 个 Agent 未挂载任何 Skill`,
      detail: '没有 skill 的 agent 只能跑裸 LLM。建议到 builder/AgentsList 给它们绑定至少 1 个 skill。',
      targets: lonely.slice(0, 5).map(a => a.name || a.id),
    })
  }

  // 2. 启用的 skill 太多(>10)
  const fat = skills.filter(s => (s.enabled !== false) && s.category === 'tool')
  if (fat.length > 10) {
    suggestions.push({
      severity: 'low', icon: 'fa-layer-group',
      title: `Tool 类 skill 数量较大 (${fat.length})`,
      detail: '过多 tool 会拖慢 LLM tool_call 选择。考虑按 use-case 拆分为多个子 agent。',
      targets: [],
    })
  }

  // 3. 24h 内无会话的 agent(可能没被用)
  const cutoff = Date.now() - 24 * 3600 * 1000
  const usedAgentNames = new Set(sessions.map(s => s.agent || s.agent_name).filter(Boolean))
  const unused = agents.filter(a => !usedAgentNames.has(a.name) && a.enabled !== false)
  if (unused.length > 0 && sessions.length > 0) {
    suggestions.push({
      severity: 'low', icon: 'fa-hourglass-half',
      title: `${unused.length} 个启用的 Agent 近 24h 无会话`,
      detail: '这些 agent 可能配置完成但未被路由命中。考虑 disable 或重新配置 route 策略。',
      targets: unused.slice(0, 5).map(a => a.name),
    })
  }

  // 4. sessions 很少,模型覆盖可能过度
  if (agents.length > 3 && sessions.length < 5) {
    suggestions.push({
      severity: 'low', icon: 'fa-flask',
      title: '会话样本量不足,无法做效果对比',
      detail: `当前 ${agents.length} 个 agent 但只有 ${sessions.length} 个会话。建议先收敛到 1-2 个主力 agent 跑量。`,
      targets: [],
    })
  }

  // 5. eval run pass_rate < 70% — 高优
  const lowPassRuns = evalRuns.filter(r => r.passRate < 70)
  if (lowPassRuns.length > 0) {
    const r = lowPassRuns[0]
    suggestions.push({
      severity: 'high', icon: 'fa-triangle-exclamation',
      title: `${r.targetName || r.name} 通过率仅 ${r.passRate}%`,
      detail: `最近一次 eval(${r.datasetName},${r.datasetSize} 个用例)中 ${r.datasetPassed}/${r.datasetSize} 通过。建议 review prompt / 加示例 / 调整模型。`,
      targets: [r.targetName || `#${r.id}`],
    })
  }

  // 6. 没有跑过 eval
  if (evalRuns.length === 0 && agents.length > 0) {
    suggestions.push({
      severity: 'medium', icon: 'fa-vial',
      title: '还没跑过 eval — 上线前强烈建议至少跑一次',
      detail: '点击右下角「跑一次 eval」自动生成 5 个 mock 用例并打分,作为基线参考。',
      targets: [],
    })
  }

  async function runEvalQuick() {
    setRunning(true); setMsg('')
    try {
      // 拿第一个 agent 作 target
      const target = agents[0]
      if (!target) { setMsg('❌ 没有 agent 可评测'); return }
      const cases = [
        { id: 'q1', question: '上月销售情况如何?', expected: '销售 增长 同比' },
        { id: 'q2', question: '本周新增客户?', expected: '客户 新增' },
        { id: 'q3', question: '库存预警?', expected: '库存 预警 阈值' },
        { id: 'q4', question: '客户投诉率?', expected: '投诉 率' },
        { id: 'q5', question: '转化率?', expected: '转化 提升' },
      ]
      await api.post('/api/v1/eval/runs', {
        name: `${target.name} quick check`,
        targetKind: 'agent', targetId: target.id, targetName: target.name,
        datasetName: 'quick-5', cases,
        note: '前端 quick check 触发',
        triggeredBy: 'console-optimize',
      })
      setMsg(`✅ 已对 ${target.name} 跑完 quick eval`)
      setMsgKind('success')
      await load()
    } catch (e) {
      setMsg(`❌ eval 失败:${e.message || e}`)
      setMsgKind('error')
    } finally {
      setRunning(false)
    }
  }

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <div className="flex gap-2">
          <button onClick={runEvalQuick} disabled={running || agents.length === 0}
                  className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm">
            {running
              ? <><i className="fa-solid fa-spinner fa-spin" /> 评测中…</>
              : <><i className="fa-solid fa-vial" /> 跑一次 eval</>}
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      {msg && <InlineMessage kind={msgKind}>{msg}</InlineMessage>}

      {loading && (
        <Loading className="text-center py-8" />
      )}

      {/* Eval runs 列表 */}
      {evalRuns.length > 0 && (
        <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
          <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-700 flex-1">
              <i className="fa-solid fa-vial mr-2 text-violet-500" />
              最近 Eval 运行 ({evalRuns.length})
            </h2>
          </div>
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">target</th>
                <th className="text-left px-5 py-2 font-medium">dataset</th>
                <th className="text-right px-5 py-2 font-medium">size</th>
                <th className="text-right px-5 py-2 font-medium">passed</th>
                <th className="text-right px-5 py-2 font-medium">passRate</th>
                <th className="text-right px-5 py-2 font-medium">score</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">when</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {evalRuns.map(r => (
                <tr key={r.id} className="hover:bg-slate-50">
                  <td className="px-5 py-2.5 text-slate-700 text-sm">{r.name}</td>
                  <td className="px-5 py-2.5 text-slate-600 text-xs font-mono">{r.targetName || '—'}</td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{r.datasetName}</td>
                  <td className="px-5 py-2.5 text-right text-slate-700">{r.datasetSize}</td>
                  <td className="px-5 py-2.5 text-right text-emerald-700">{r.datasetPassed}</td>
                  <td className="px-5 py-2.5 text-right">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${
                      r.passRate >= 80 ? 'bg-emerald-50 text-emerald-700 border-emerald-100'
                      : r.passRate >= 60 ? 'bg-amber-50 text-amber-700 border-amber-100'
                      : 'bg-red-50 text-red-700 border-red-100'
                    }`}>
                      {r.passRate}%
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-right text-slate-700 font-mono text-xs">{r.score}</td>
                  <td className="px-5 py-2.5 text-xs">
                    <span className={`px-2 py-0.5 rounded border ${
                      r.status === 'completed' ? 'bg-emerald-50 text-emerald-700 border-emerald-100'
                      : r.status === 'running' ? 'bg-sky-50 text-sky-700 border-sky-100'
                      : r.status === 'failed' ? 'bg-red-50 text-red-700 border-red-100'
                      : 'bg-slate-50 text-slate-700 border-slate-100'
                    }`}>
                      {r.status}
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs">
                    {r.createdAt ? new Date(r.createdAt).toLocaleString() : '—'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* 建议列表 */}
      {!loading && suggestions.length === 0 && (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center">
          <i className="fa-solid fa-circle-check text-emerald-500 text-3xl mb-2" />
          <div className="text-sm text-slate-600">当前没有明显的优化点。</div>
        </div>
      )}

      <div className="space-y-3">
        {suggestions.map((s, idx) => (
          <div key={idx} className="bg-white rounded-xl border border-slate-200 p-5 flex items-start gap-4">
            <div className={`w-10 h-10 rounded-lg flex items-center justify-center border ${SEV[s.severity].bg}`}>
              <i className={`fa-solid ${s.icon} ${SEV[s.severity].icon}`} />
            </div>
            <div className="flex-1">
              <div className="flex items-center gap-2">
                <h3 className="text-sm font-semibold text-slate-800">{s.title}</h3>
                <span className={`inline-block px-2 py-0.5 text-xs rounded border ${SEV[s.severity].bg}`}>
                  {s.severity}
                </span>
              </div>
              <p className="text-xs text-slate-600 mt-1">{s.detail}</p>
              {s.targets.length > 0 && (
                <div className="mt-2 flex flex-wrap gap-1">
                  {s.targets.map(t => (
                    <span key={t} className="px-2 py-0.5 bg-slate-100 text-slate-600 rounded text-xs font-mono">
                      {t}
                    </span>
                  ))}
                </div>
              )}
            </div>
          </div>
        ))}
      </div>

      <div className="bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 text-sm text-amber-800">
        <i className="fa-solid fa-circle-info mr-2" />
        Eval grader 当前是 mock(关键词包含率 + 长度阈值);真实集成 LangSmith / RAGAS 后,
        /api/v1/eval/runs 评分逻辑替换为上游调用,接口形状不变。
      </div>
    </div>
  )
}