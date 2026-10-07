import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api } from '../../services/api'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { InlineMessage } from '../../components/common/InlineMessage'

const EMPTY = {
  name: '',
  description: '',
  system_prompt: '',
  welcome_message: '',
  model_id: 'deepseek-v4-flash',
  temperature: 0.7,
  skill_ids: [],
  knowledge_ids: [],
}

function itemsOf(value) {
  return Array.isArray(value) ? value : (value?.items || [])
}

function normalizeAgentIds(skill) {
  // Phase P1-A — accept both gateway agent_ids[] (new wire) and legacy
  // single agent_id string. Return [] when neither is present.
  if (Array.isArray(skill.agentIds) && skill.agentIds.length > 0) {
    return skill.agentIds.map(String).filter(s => s && s.trim())
  }
  if (Array.isArray(skill.agent_ids) && skill.agent_ids.length > 0) {
    return skill.agent_ids.map(String).filter(s => s && s.trim())
  }
  if (skill.agentId) return [String(skill.agentId)]
  if (skill.agent_id) return [String(skill.agent_id)]
  return []
}

export default function AgentDetail() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [form, setForm] = useState(EMPTY)
  const [skills, setSkills] = useState([])
  const [knowledge, setKnowledge] = useState([])
  const [models, setModels] = useState([])
  const [meta, setMeta] = useState({ publishedVersion: 0, draftVersion: 1 })
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [publishing, setPublishing] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const [agent, config, skillResponse, modelResponse, knowledgeResponse] = await Promise.all([
        api.get(`/api/v1/agents/${id}`),
        api.get(`/api/v1/agents/${id}/config`),
        api.get('/api/v1/skills?page=1&pageSize=100'),
        api.get('/api/v1/models?page=1&pageSize=100'),
        api.get('/api/v1/knowledge?page=1&pageSize=100'),
      ])
      const draft = config?.draft || {}
      setForm({
        ...EMPTY,
        name: agent?.name || '',
        description: agent?.description || '',
        system_prompt: draft.system_prompt || '',
        welcome_message: draft.welcome_message || '',
        model_id: draft.model_id || 'deepseek-v4-flash',
        temperature: Number.isFinite(Number(draft.temperature)) ? Number(draft.temperature) : 0.7,
        skill_ids: (draft.skill_ids || []).map(String),
        knowledge_ids: (draft.knowledge_ids || []).map(String),
      })
      setMeta({
        publishedVersion: config?.published_version || 0,
        draftVersion: config?.draft_version || 1,
      })
      setSkills(itemsOf(skillResponse))
      setModels(itemsOf(modelResponse))
      setKnowledge(itemsOf(knowledgeResponse))
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [id])

  const modelOptions = useMemo(() => {
    const values = models.map(m => ({ value: m.modelId || m.model_id, label: m.displayName || m.modelName || m.model_id }))
    if (!values.some(m => m.value === form.model_id) && form.model_id) {
      values.unshift({ value: form.model_id, label: `${form.model_id}（当前配置）` })
    }
    return values.filter(m => m.value)
  }, [models, form.model_id])

  function update(key, value) {
    setForm(current => ({ ...current, [key]: value }))
    setMessage('')
  }

  function toggleSkill(skillId) {
    const value = String(skillId)
    update('skill_ids', form.skill_ids.includes(value)
      ? form.skill_ids.filter(idValue => idValue !== value)
      : [...form.skill_ids, value])
  }

  function toggleKnowledge(resourceId) {
    const value = String(resourceId)
    update('knowledge_ids', form.knowledge_ids.includes(value)
      ? form.knowledge_ids.filter(idValue => idValue !== value)
      : [...form.knowledge_ids, value])
  }

  async function save() {
    if (!form.name.trim()) {
      setError('Agent 名称不能为空')
      return false
    }
    setSaving(true)
    setError('')
    setMessage('')
    try {
      await api.put(`/api/v1/agents/${id}`, {
        name: form.name.trim(),
        description: form.description.trim(),
      })
      const config = await api.put(`/api/v1/agents/${id}/config`, {
        system_prompt: form.system_prompt,
        welcome_message: form.welcome_message,
        model_id: form.model_id,
        temperature: Number(form.temperature),
        skill_ids: form.skill_ids.map(Number),
        knowledge_ids: form.knowledge_ids.map(Number),
      })
      setMeta(current => ({ ...current, draftVersion: config?.draft_version || current.draftVersion }))
      setMessage('草稿已保存')
      return true
    } catch (e) {
      setError(String(e.message || e))
      return false
    } finally {
      setSaving(false)
    }
  }

  async function publish() {
    setPublishing(true)
    setError('')
    setMessage('')
    try {
      const result = await api.post(`/api/v1/agents/${id}/publish`)
      setMeta(current => ({ ...current, publishedVersion: result?.published_version || current.publishedVersion + 1 }))
      setMessage('已发布，用户对话将使用这份配置')
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setPublishing(false)
    }
  }

  if (loading) return <Loading label="加载 Agent 配置中…" />

  return (
    <div className="max-w-5xl space-y-5">
      <div className="flex items-center justify-between">
        <div>
          <Link to="/admin/builder/agents" className="text-xs text-brand-600 hover:underline">← 返回 Agent 列表</Link>
          <h1 className="text-xl font-bold mt-2">配置 Agent</h1>
          <p className="text-slate-500 text-sm mt-1">Agent 是平台运行时的核心配置单元，保存后发布才会对用户生效。</p>
        </div>
        <div className="text-right text-xs text-slate-500">
          <div>草稿 v{meta.draftVersion}</div>
          <div>已发布 v{meta.publishedVersion || '—'}</div>
        </div>
      </div>

      {error && <ErrorState error={error} />}
      {message && !error && <InlineMessage kind="success">{message}</InlineMessage>}

      <section className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div><h2 className="font-semibold">基础信息</h2><p className="text-xs text-slate-400 mt-1">定义用户看到的 Agent 身份。</p></div>
        <label className="block text-sm">名称
          <input value={form.name} onChange={e => update('name', e.target.value)} maxLength={64}
                 className="mt-1 w-full px-3 py-2 border border-slate-200 rounded-lg" />
        </label>
        <label className="block text-sm">描述
          <textarea value={form.description} onChange={e => update('description', e.target.value)} rows={2}
                    className="mt-1 w-full px-3 py-2 border border-slate-200 rounded-lg resize-none" />
        </label>
      </section>

      <section className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div><h2 className="font-semibold">行为与模型</h2><p className="text-xs text-slate-400 mt-1">这是发布后实际注入运行时的配置。</p></div>
        <label className="block text-sm">System Prompt
          <textarea value={form.system_prompt} onChange={e => update('system_prompt', e.target.value)} rows={6}
                    placeholder="例如：你是一个专业的销售分析助手……"
                    className="mt-1 w-full px-3 py-2 border border-slate-200 rounded-lg resize-y" />
        </label>
        <label className="block text-sm">欢迎语
          <input value={form.welcome_message} onChange={e => update('welcome_message', e.target.value)}
                 className="mt-1 w-full px-3 py-2 border border-slate-200 rounded-lg" />
        </label>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <label className="block text-sm">模型
            <select value={form.model_id} onChange={e => update('model_id', e.target.value)}
                    className="mt-1 w-full px-3 py-2 border border-slate-200 rounded-lg">
              {modelOptions.length === 0 && <option value={form.model_id}>{form.model_id}</option>}
              {modelOptions.map(model => <option key={model.value} value={model.value}>{model.label}</option>)}
            </select>
          </label>
          <label className="block text-sm">Temperature：{form.temperature}
            <input type="range" min="0" max="2" step="0.1" value={form.temperature}
                   onChange={e => update('temperature', Number(e.target.value))}
                   className="mt-3 w-full" />
          </label>
        </div>
      </section>

      <section className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div><h2 className="font-semibold">技能能力</h2><p className="text-xs text-slate-400 mt-1">至少绑定一个技能后才能发布 Agent。</p></div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {skills.map(skill => {
            const skillId = String(skill.id)
            const checked = form.skill_ids.includes(skillId)
            const boundIds = normalizeAgentIds(skill)
            const isShared = boundIds.length > 1
            return (
              <button key={skillId} type="button" onClick={() => toggleSkill(skillId)}
                      className={`text-left rounded-lg border p-3 ${checked ? 'border-brand-400 bg-brand-50' : 'border-slate-200 hover:border-slate-300'}`}>
                <div className="flex items-center justify-between">
                  <span className="font-medium text-sm inline-flex items-center gap-2">
                    {skill.displayName || skill.name}
                    {isShared && (
                      <span title={`该技能还被 ${boundIds.length - 1} 个其他智能体共享`}
                            className="inline-flex items-center gap-0.5 px-1.5 py-0.5 text-[10px] rounded-full bg-violet-50 text-violet-700 border border-violet-200">
                        <i className="fa-solid fa-share-nodes text-[9px]" /> 共享
                      </span>
                    )}
                  </span>
                  <i className={`fa-solid ${checked ? 'fa-circle-check text-brand-600' : 'fa-circle text-slate-300'}`} />
                </div>
                <p className="text-xs text-slate-500 mt-1">{skill.description || '暂无描述'}</p>
              </button>
            )
          })}
          {skills.length === 0 && <div className="text-sm text-slate-400">暂无可用技能，请先在技能管理中创建。</div>}
        </div>
      </section>

      <section className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div><h2 className="font-semibold">知识库</h2><p className="text-xs text-slate-400 mt-1">可选。发布后，运行时会将选中的知识库注入检索配置。</p></div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          {knowledge.map(item => {
            const resourceId = String(item.id || item.knowledgeId || item.knowledge_id)
            const checked = form.knowledge_ids.includes(resourceId)
            return (
              <button key={resourceId} type="button" onClick={() => toggleKnowledge(resourceId)}
                      className={`text-left rounded-lg border p-3 ${checked ? 'border-brand-400 bg-brand-50' : 'border-slate-200 hover:border-slate-300'}`}>
                <div className="flex items-center justify-between">
                  <span className="font-medium text-sm">{item.name || item.title || '未命名知识库'}</span>
                  <i className={`fa-solid ${checked ? 'fa-circle-check text-brand-600' : 'fa-circle text-slate-300'}`} />
                </div>
                <p className="text-xs text-slate-500 mt-1">{item.description || item.meta || '暂无描述'}</p>
              </button>
            )
          })}
          {knowledge.length === 0 && <div className="text-sm text-slate-400">暂无可用知识库，可先在知识库管理中创建。</div>}
        </div>
      </section>

      <div className="flex items-center justify-end gap-3 pb-6">
        <button type="button" onClick={() => navigate('/admin/builder/agents')}
                className="px-4 py-2 text-sm border border-slate-200 rounded-lg">取消</button>
        <button type="button" onClick={save} disabled={saving || publishing}
                className="px-4 py-2 text-sm border border-brand-200 text-brand-700 rounded-lg disabled:opacity-50">
          {saving ? '保存中…' : '保存草稿'}
        </button>
        <button type="button" onClick={async () => { const saved = await save(); if (saved) await publish() }} disabled={saving || publishing}
                className="px-4 py-2 text-sm bg-brand-500 hover:bg-brand-600 text-white rounded-lg disabled:opacity-50">
          {publishing ? '发布中…' : '保存并发布'}
        </button>
      </div>
    </div>
  )
}
