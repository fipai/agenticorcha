import { useEffect, useState } from 'react'
import { createManagedSkill, listManagedSkills, updateManagedSkill } from '../services/capabilityService'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty } from '../components/common/Loading'

function CapabilitiesSkillsPage() {
  const [skills, setSkills] = useState([])
  const [keyword, setKeyword] = useState('')
  const [form, setForm] = useState({ name: '', description: '', type: 'builtin' })
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [editing, setEditing] = useState(null)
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

  async function saveEdit(event) {
    event.preventDefault(); setSaving(true); setError('')
    try { await updateManagedSkill(editing.id, { name: editing.name.trim(), displayName: editing.displayName.trim(), type: editing.type, description: editing.description.trim(), version: editing.version.trim(), author: editing.author.trim() }); setEditing(null); await load() } catch (e) { setError(e.message || '技能更新失败') } finally { setSaving(false) }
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
        <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">技能</th><th className="px-5 py-3 font-medium">类型</th><th className="px-5 py-3 font-medium">描述</th><th className="px-5 py-3 font-medium">状态</th><th className="px-5 py-3 text-right font-medium">操作</th></tr></thead><tbody className="divide-y divide-slate-100">{filtered.map((skill) => <tr key={skill.id || skill.skillId} className="hover:bg-slate-50"><td className="px-5 py-3 font-medium text-slate-800">{skill.nameCn || skill.name_cn || skill.name}{skill.dataSource === 'DEMO' && <DemoDataChip />}</td><td className="px-5 py-3 text-xs text-slate-500">{skill.type || skill.skillType || 'custom'}</td><td className="max-w-md truncate px-5 py-3 text-slate-500">{skill.description || skill.desc || '暂无描述'}</td><td className="px-5 py-3"><span className="rounded-full bg-emerald-50 px-2 py-1 text-xs text-emerald-700">{skill.status || 'active'}</span></td><td className="px-5 py-3 text-right"><button onClick={() => setEditing({ id: skill.id || skill.skillId, name: skill.name || '', displayName: skill.displayName || skill.nameCn || skill.name_cn || '', type: skill.type || skill.skillType || 'custom', description: skill.description || '', version: skill.version || '', author: skill.author || '' })} className="text-sm font-medium text-brand-600 hover:text-brand-700">编辑</button></td></tr>)}</tbody></table></div>
      )}
      {editing && <form onSubmit={saveEdit} className="rounded-xl border border-brand-200 bg-brand-50/40 p-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">技能编辑</p><h2 className="mt-1 text-lg font-semibold text-slate-800">{editing.displayName || editing.name}</h2></div><button type="button" onClick={() => setEditing(null)} className="text-slate-400"><i className="fas fa-xmark" /></button></div><div className="mt-4 grid gap-3 md:grid-cols-2"><input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })} placeholder="技能标识" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><input value={editing.displayName} onChange={(e) => setEditing({ ...editing, displayName: e.target.value })} placeholder="显示名称" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><select value={editing.type} onChange={(e) => setEditing({ ...editing, type: e.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"><option value="builtin">内置技能</option><option value="custom">自定义技能</option></select><input value={editing.version} onChange={(e) => setEditing({ ...editing, version: e.target.value })} placeholder="版本，例如 1.0.0" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><input value={editing.author} onChange={(e) => setEditing({ ...editing, author: e.target.value })} placeholder="维护人" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><textarea rows="3" value={editing.description} onChange={(e) => setEditing({ ...editing, description: e.target.value })} placeholder="技能用途描述" className="resize-none rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm md:col-span-2" /></div><div className="mt-4 flex justify-end"><button disabled={saving} className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{saving ? '保存中…' : '保存技能'}</button></div></form>}
    </section>
  )
}

export default CapabilitiesSkillsPage
