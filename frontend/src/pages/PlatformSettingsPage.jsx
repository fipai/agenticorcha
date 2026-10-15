import { useEffect, useState } from 'react'
import { listPlatformSettings, savePlatformSettings } from '../services/platformSettingsService'

const integrationDefaults = [
  { id: 'datacognis', name: 'DataCognis', description: '接收数据异常和洞察事件，向任务提供数据集。', icon: 'fa-database', endpoint: 'https://datacognis.fipai.cn', enabled: false },
  { id: 'decisionops', name: 'DecisionOps', description: '接收决策执行指令并回传任务结果。', icon: 'fa-scale-balanced', endpoint: 'https://decisionops.fipai.cn', enabled: false },
  { id: 'webhook', name: '外部 Webhook', description: '将任务状态和业务交付物事件推送到外部系统。', icon: 'fa-webhook', endpoint: '', enabled: false },
]

const notificationDefaults = [
  { id: 'in-app', name: '站内通知', description: '在 AgenticOrcha 内提示任务完成、审核和异常。', icon: 'fa-bell', enabled: true, target: '当前用户' },
  { id: 'email', name: '邮件通知', description: '向指定邮箱发送失败告警和业务交付提醒。', icon: 'fa-envelope', enabled: false, target: '' },
  { id: 'webhook', name: 'Webhook 通知', description: '将任务事件推送到企业协同或消息系统。', icon: 'fa-paper-plane', enabled: false, target: '' },
]

function readSettings(key, fallback) {
  try { const raw = localStorage.getItem(key); return raw ? JSON.parse(raw) : fallback } catch { return fallback }
}

function PlatformSettingsPage({ mode = 'integrations' }) {
  const isIntegrations = mode === 'integrations'
  const storageKey = `agenticorcha_${mode}_settings`
  const [items, setItems] = useState(() => readSettings(storageKey, isIntegrations ? integrationDefaults : notificationDefaults))
  const [notice, setNotice] = useState('')

  const defaults = isIntegrations ? integrationDefaults : notificationDefaults

  useEffect(() => {
    let active = true
    listPlatformSettings(mode).then((saved) => {
      if (!active) return
      const byKey = new Map((Array.isArray(saved) ? saved : []).map((item) => [item.key, item]))
      setItems(defaults.map((item) => ({ ...item, ...(byKey.get(item.id) || {}) })))
    }).catch(() => {
      if (active) setItems(readSettings(storageKey, defaults))
    })
    return () => { active = false }
  }, [storageKey, mode])

  function update(id, patch) { setItems((current) => current.map((item) => item.id === id ? { ...item, ...patch } : item)) }

  async function save() {
    try {
      await savePlatformSettings(mode, items)
      setNotice('配置已保存到当前租户。')
    } catch {
      localStorage.setItem(storageKey, JSON.stringify(items))
      setNotice('控制面暂不可用，配置已临时保存在当前浏览器。')
    }
  }

  return <section className="max-w-6xl space-y-5"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">平台管理</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">{isIntegrations ? '集成配置' : '通知配置'}</h1><p className="mt-2 text-sm text-slate-500">{isIntegrations ? '连接 DataCognis、DecisionOps 和外部系统，形成数据→决策→执行闭环。' : '配置任务完成、人工审核和异常告警的业务通知方式。'}</p></div><div className="rounded-lg border border-amber-100 bg-amber-50 px-4 py-3 text-sm text-amber-800">配置保存到当前租户；账户、租户和权限仍由 07Account 统一管理。控制面不可用时才使用当前浏览器的离线配置。</div>{notice && <div className="rounded-lg border border-emerald-100 bg-emerald-50 px-4 py-3 text-sm text-emerald-700">{notice}</div>}<div className="grid gap-4 md:grid-cols-2">{items.map((item) => <article key={item.id} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"><div className="flex items-start justify-between gap-3"><div className="flex items-center gap-3"><div className="flex h-10 w-10 items-center justify-center rounded-xl bg-brand-50 text-brand-600"><i className={`fas ${item.icon}`} /></div><div><h2 className="font-semibold text-slate-800">{item.name}</h2><p className="mt-1 text-xs text-slate-400">{item.description}</p></div></div><label className="relative inline-flex cursor-pointer items-center"><input type="checkbox" className="peer sr-only" checked={item.enabled} onChange={(e) => update(item.id, { enabled: e.target.checked })} /><span className="h-6 w-11 rounded-full bg-slate-200 after:absolute after:left-[2px] after:top-[2px] after:h-5 after:w-5 after:rounded-full after:bg-white after:transition-all after:content-[''] peer-checked:bg-brand-500 peer-checked:after:translate-x-5" /></label></div><div className="mt-5 border-t border-slate-100 pt-4">{isIntegrations ? <input value={item.endpoint} onChange={(e) => update(item.id, { endpoint: e.target.value })} placeholder="服务地址或 Webhook URL" className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" /> : <input value={item.target} onChange={(e) => update(item.id, { target: e.target.value })} placeholder={item.id === 'in-app' ? '当前用户' : '邮箱或 Webhook URL'} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" />}<p className="mt-2 text-xs text-slate-400">{item.enabled ? '已启用配置' : '未启用'}</p></div></article>)}</div><div className="flex justify-end"><button onClick={save} className="rounded-lg bg-brand-500 px-5 py-2 text-sm font-medium text-white hover:bg-brand-600">保存配置</button></div></section>
}

export default PlatformSettingsPage
