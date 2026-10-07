import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../../services/api'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '✨ 创建智能体'
const DESC = '填写名称和描述即可快速创建'

export default function AgentCreate() {
  const nav = useNavigate()
  const [form, setForm] = useState({
    name: '',
    description: '',
    identity: 'AgenticOrcha',
    ownerType: 'PLATFORM',
  })
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  function update(k, v) { setForm(f => ({ ...f, [k]: v })) }

  async function submit(e) {
    e.preventDefault()
    if (!form.name.trim()) { setError('名称不能为空'); return }
    setSubmitting(true)
    setError('')
    try {
      const created = await api.post('/api/v1/agents', {
        name: form.name.trim(),
        description: form.description.trim(),
        identity: form.identity,
        ownerType: form.ownerType,
      })
      const createdId = created?.id || created?.agentId
      nav(createdId ? `/admin/builder/agents/${createdId}` : '/admin/builder/agents')
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="max-w-2xl space-y-4">
      <div>
        <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
        <p className="text-slate-500 text-sm">{DESC}</p>
      </div>

      <form onSubmit={submit} className="bg-white rounded-xl border border-slate-200 p-6 space-y-5">
        <div>
          <label className="block text-sm font-medium text-slate-700 mb-1">名称 <span className="text-red-500">*</span></label>
          <input
            type="text" maxLength={64} required value={form.name}
            onChange={e => update('name', e.target.value)}
            placeholder="例如：销售分析助手"
            className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200"
          />
          <div className="text-xs text-slate-400 mt-1">{form.name.length}/64</div>
        </div>

        <div>
          <label className="block text-sm font-medium text-slate-700 mb-1">描述</label>
          <textarea
            rows={3} maxLength={512} value={form.description}
            onChange={e => update('description', e.target.value)}
            placeholder="智能体的能力描述（可选）"
            className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 resize-none"
          />
          <div className="text-xs text-slate-400 mt-1">{form.description.length}/512</div>
        </div>

        <div className="grid grid-cols-2 gap-4">
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">所有者类型</label>
            <select value={form.ownerType} onChange={e => update('ownerType', e.target.value)}
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200">
              <option value="PLATFORM">PLATFORM（平台）</option>
              <option value="TENANT">TENANT（租户）</option>
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">身份标识</label>
            <input type="text" maxLength={64} value={form.identity}
                   onChange={e => update('identity', e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
        </div>

        {error && <InlineMessage kind="error">提交失败:{error}</InlineMessage>}

        <div className="flex items-center justify-end gap-3 pt-2">
          <button type="button" onClick={() => nav('/admin/builder/agents')}
                  className="px-4 py-2 text-sm border border-slate-200 rounded-lg hover:bg-slate-50">
            取消
          </button>
          <button type="submit" disabled={submitting}
                  className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm font-medium">
            {submitting ? <><i className="fa-solid fa-spinner fa-spin" /> 提交中…</> : '创建'}
          </button>
        </div>
      </form>
    </div>
  )
}
