import { useEffect, useState } from 'react'
import { createManagedSkill, listManagedSkills } from '../services/capabilityService'
import { Loading, Empty } from '../components/common/Loading'

function CapabilitiesSkillsPage() {
  const [skills, setSkills] = useState([])
  const [keyword, setKeyword] = useState('')
  const [form, setForm] = useState({ name: '', description: '', type: 'builtin' })
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      setSkills(await listManagedSkills())
    } catch (e) {
      setError(e.message || '技能加载失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  async function submit(event) {
    event.preventDefault()
    if (!form.name.trim()) return
    setSaving(true)
    setError('')
    try {
      await createManagedSkill({ ...form, name: form.name.trim(), description: form.description.trim() })
      setForm({ name: '', description: '', type: 'builtin' })
      await load()
    } catch (e) {
      setError(e.message || '技能创建失败')
    } finally {
      setSaving(false)
    }
  }

  const filtered = skills.filter((skill) => `${skill.name || ''} ${skill.nameCn || skill.name_cn || ''} ${skill.description || ''}`.toLowerCase().includes(keyword.toLowerCase()))

  return (
    <section className="max-w-6xl space-y-5">
      <div>
        <p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">能力配置</p>
        <h1 className="mt-1 text-2xl font-semibold text-ink-900">技能</h1>
        <p className="mt-2 text-sm text-slate-500">定义智能体可以调用的业务能力，工具和 MCP 作为技能的高级配置。</p>
      </div>

      <form onSubmit={submit} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-[1fr_1.5fr_150px_auto]">
        <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="技能名称，例如：销售数据查询" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400" />
        <input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} placeholder="技能用途描述" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400" />
        <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400"><option value="builtin">内置技能</option><option value="custom">自定义技能</option></select>
        <button disabled={saving || !form.name.trim()} className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{saving ? '创建中…' : '创建技能'}</button>
      </form>

      <div className="flex items-center justify-between gap-3"><div className="relative max-w-sm flex-1"><i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" /><input value={keyword} onChange={(e) => setKeyword(e.target.value)} placeholder="搜索技能" className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" /></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>
      {error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
      {loading ? <Loading text="加载技能..." /> : filtered.length === 0 ? <Empty text="暂无匹配的技能" /> : (
        <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">技能</th><th className="px-5 py-3 font-medium">类型</th><th className="px-5 py-3 font-medium">描述</th><th className="px-5 py-3 font-medium">状态</th></tr></thead><tbody className="divide-y divide-slate-100">{filtered.map((skill) => <tr key={skill.id || skill.skillId} className="hover:bg-slate-50"><td className="px-5 py-3 font-medium text-slate-800">{skill.nameCn || skill.name_cn || skill.name}</td><td className="px-5 py-3 text-xs text-slate-500">{skill.type || skill.skillType || 'custom'}</td><td className="max-w-md truncate px-5 py-3 text-slate-500">{skill.description || skill.desc || '暂无描述'}</td><td className="px-5 py-3"><span className="rounded-full bg-emerald-50 px-2 py-1 text-xs text-emerald-700">{skill.status || 'active'}</span></td></tr>)}</tbody></table></div>
      )}
    </section>
  )
}

export default CapabilitiesSkillsPage
