import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { InlineMessage } from '../../components/common/InlineMessage'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '📈 效果优化'
const DESC = '基于 eval harness 跑分 + 启发式规则给出改进建议(P2-8)'

const SEV = {
  high:   { bg: 'bg-red-50 text-red-700 border-red-100', icon: 'text-red-500' },
  medium: { bg: 'bg-amber-50 text-amber-700 border-amber-100', icon: 'text-amber-500' },
  low:    { bg: 'bg-sky-50 text-sky-700 border-sky-100', icon: 'text-sky-500' },
}

const CASES_TEMPLATE = `[
  {
    "id": "q1",
    "question": "上月华东销售情况?",
    "expected": "华东 销售 环比",
    "actual": "把 agent 的真实回答粘到这里"
  }
]`

export default function Optimize() {
  const [running, setRunning] = useState(false)
  const [msg, setMsg] = useState('')
  const [msgKind, setMsgKind] = useState('info')
  const [showForm, setShowForm] = useState(false)
  const [targetId, setTargetId] = useState('')
  const [datasetName, setDatasetName] = useState('')
  const [casesText, setCasesText] = useState(CASES_TEMPLATE)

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

  // 2. 启用的 tool 类 skill 太多(>10)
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

  // 5. 真实评分(非 mock)的 eval run 通过率 < 70% — 高优
  const realRuns = evalRuns.filter(r => r.passRate != null && !r.mockScored)
  const lowPassRuns = realRuns.filter(r => r.passRate < 70)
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
      title: '还没跑过 eval — 上线前建议至少跑一次',
      detail: '平台没有内置的评测执行器:跑一次 eval 需要你自己提供问题与被评测 agent 的真实回答,评分器按关键词命中率打分。',
      targets: [],
    })
  }

  /**
   * 解析用户填的用例。
   * 每条用例必须带 actual(被评测 agent 的真实回答)—— 没有它就没有可评分的
   * 内容,平台不会替用户编一个答案出来。
   */
  function parseCases() {
    let parsed
    try {
      parsed = JSON.parse(casesText)
    } catch (e) {
      return { error: `用例不是合法 JSON:${e.message}` }
    }
    if (!Array.isArray(parsed) || parsed.length === 0) {
      return { error: '用例必须是非空数组' }
    }
    const missing = []
    parsed.forEach((c, i) => {
      if (!c || typeof c !== 'object') { missing.push(`第 ${i + 1} 条不是对象`); return }
      if (!c.actual || !String(c.actual).trim()) {
        missing.push(`第 ${i + 1} 条缺 actual`)
      }
    })
    if (missing.length > 0) {
      return { error: `每条用例都要填 actual(被评测 agent 的真实回答):${missing.join('、')}` }
    }
    return { cases: parsed }
  }

  async function runEval() {
    const target = agents.find(a => String(a.id) === String(targetId)) || agents[0]
    if (!target) { setMsgWith('error', '❌ 没有 agent 可评测'); return }
    const parsed = parseCases()
    if (parsed.error) { setMsgWith('error', `❌ ${parsed.error}`); return }

    setRunning(true); setMsg('')
    try {
      await api.post('/api/v1/eval/runs', {
        name: `${target.name} ${datasetName || 'eval'}`,
        targetKind: 'agent', targetId: target.id, targetName: target.name,
        datasetName: datasetName || 'custom',
        cases: parsed.cases,
        note: 'console-optimize 手工评测',
        triggeredBy: 'console-optimize',
      })
      setMsgWith('success', `✅ 已对 ${target.name} 跑完 ${parsed.cases.length} 条用例`)
      await load()
    } catch (e) {
      setMsgWith('error', `❌ eval 失败:${e.message || e}`)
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
          <button onClick={() => setShowForm(v => !v)} disabled={agents.length === 0}
                  className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm">
            <i className="fa-solid fa-vial" /> 跑一次 eval
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      {msg && <InlineMessage kind={msgKind}>{msg}</InlineMessage>}

      {showForm && (
        <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-3">
          <div className="text-sm font-semibold text-slate-800">新建评测</div>
          <p className="text-xs text-slate-500">
            平台没有内置的评测执行器,不会替 agent 生成回答。每条用例请填上
            <code className="mx-1">actual</code>——被评测 agent 的真实回答;
            评分器按 <code>expected</code> 的关键词命中率打分(近似,不是 LLM judge)。
          </p>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            <label className="block">
              <span className="text-xs text-slate-600">目标 Agent</span>
              <select value={targetId} onChange={(e) => setTargetId(e.target.value)}
                      className="mt-1 w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200">
                <option value="">{agents[0] ? `${agents[0].name}(默认第一个)` : '无可用 agent'}</option>
                {agents.map(a => (
                  <option key={a.id} value={a.id}>{a.name}</option>
                ))}
              </select>
            </label>
            <label className="block">
              <span className="text-xs text-slate-600">数据集名</span>
              <input type="text" value={datasetName} onChange={(e) => setDatasetName(e.target.value)}
                     placeholder="qa-50"
                     className="mt-1 w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
            </label>
          </div>
          <label className="block">
            <span className="text-xs text-slate-600">用例(JSON 数组)</span>
            <textarea value={casesText} onChange={(e) => setCasesText(e.target.value)} rows={9}
                      spellCheck={false}
                      className="mt-1 w-full px-3 py-2 text-xs font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </label>
          <div className="flex items-center gap-2">
            <button onClick={runEval} disabled={running}
                    className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm">
              {running
                ? <><i className="fa-solid fa-spinner fa-spin" /> 评测中…</>
                : <><i className="fa-solid fa-play" /> 提交评测</>}
            </button>
            <button onClick={() => setShowForm(false)}
                    className="px-3 py-2 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
              取消
            </button>
          </div>
        </div>
      )}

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
                  <td className="px-5 py-2.5 text-slate-700 text-sm">
                    <span className="inline-flex items-center gap-2">
                      {r.name}
                      {r.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-600 text-xs font-mono">{r.targetName || '—'}</td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{r.datasetName}</td>
                  <td className="px-5 py-2.5 text-right text-slate-700">{r.datasetSize}</td>
                  <td className="px-5 py-2.5 text-right text-emerald-700">{r.datasetPassed}</td>
                  <td className="px-5 py-2.5 text-right">
                    {r.passRate == null ? (
                      <span className="text-slate-400" title="没有真实回答的用例不参与评分">—</span>
                    ) : (
                      <span className={`inline-block px-2 py-0.5 text-xs rounded border ${
                        r.passRate >= 80 ? 'bg-emerald-50 text-emerald-700 border-emerald-100'
                        : r.passRate >= 60 ? 'bg-amber-50 text-amber-700 border-amber-100'
                        : 'bg-red-50 text-red-700 border-red-100'
                      }`}>
                        {r.passRate}%
                      </span>
                    )}
                    {r.mockScored && (
                      <span className="ml-1 inline-block px-1.5 h-5 text-[10px] rounded border border-amber-200 bg-amber-50 text-amber-700 align-middle"
                            title="这条 run 是旧版本打分的:网关当时会给缺回答的用例编一句假回答,分数不代表真实效果">
                        mock 评分
                      </span>
                    )}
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
        Eval grader 是关键词包含率近似(命中 expected 里的词就算分),不是 LLM judge;
        平台也不会替 agent 生成回答 —— 没有 <code>actual</code> 的用例不参与评分,
        passRate 显示「—」。接入 LangSmith / RAGAS 后,评分逻辑替换为上游调用,接口形状不变。
      </div>
    </div>
  )
}
