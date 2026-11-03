import { useState, useRef, useEffect, useCallback } from 'react'
import { useNavigate } from 'react-router-dom'
import { useUserStore } from '../../stores/userStore'
import { api } from '../../services/api'
import { DemoDataChip } from '../common/DemoDataChip'

const initial = (s) => (s || '?').trim().charAt(0).toUpperCase() || '?'

/** 搜索结果 → 站内路由。资源按 type 分流（kb → 知识库，ds → 数据集）。 */
const KIND_ROUTE = {
  agent:  (id) => `/builder/agents/${id}`,
  skill:  () => '/builder/skills',
  task:   () => '/builder/scheduler',
  resource: (hit) => (hit.resourceType === 'kb'
    ? '/builder/knowledge'
    : hit.resourceType === 'ds' ? '/builder/datasets' : '/builder/tools'),
}

const KIND_LABEL = {
  agent: '智能体',
  skill: '技能',
  task: '任务',
  resource: '资源',
}

export default function Topbar() {
  const user = useUserStore((s) => s.user)
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const [notifOpen, setNotifOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [results, setResults] = useState(null)
  const [searching, setSearching] = useState(false)
  const [searchError, setSearchError] = useState('')
  const [notifications, setNotifications] = useState([])
  const [notifError, setNotifError] = useState('')
  const ref = useRef(null)

  useEffect(() => {
    if (!open) return
    const onClick = (e) => { if (ref.current && !ref.current.contains(e.target)) setOpen(false) }
    document.addEventListener('click', onClick)
    return () => document.removeEventListener('click', onClick)
  }, [open])

  const loadNotifications = useCallback(async () => {
    try {
      const rows = await api.get('/api/v1/notifications?page=1&pageSize=50')
      setNotifications(Array.isArray(rows) ? rows : [])
      setNotifError('')
    } catch (e) {
      setNotifications([])
      setNotifError(String(e.message || e))
    }
  }, [])

  useEffect(() => { loadNotifications() }, [loadNotifications])

  // 未读数只数真实通知 —— 演示通知不算「待处理」
  const unread = notifications.filter(n => !n.read && n.dataSource !== 'DEMO').length

  async function runSearch(e) {
    e?.preventDefault()
    const q = query.trim()
    if (!q) { setResults(null); return }
    setSearching(true)
    setSearchError('')
    try {
      const r = await api.get(`/api/v1/search?q=${encodeURIComponent(q)}&limit=20`)
      setResults(Array.isArray(r?.items) ? r.items : [])
    } catch (e2) {
      setResults([])
      setSearchError(String(e2.message || e2))
    } finally {
      setSearching(false)
    }
  }

  function goto(hit) {
    const route = (KIND_ROUTE[hit.kind] || (() => '/'))(hit)
    setSearchOpen(false)
    setQuery('')
    setResults(null)
    navigate(route)
  }

  async function markAllRead() {
    try {
      await api.post('/api/v1/notifications/read-all', {})
      await loadNotifications()
    } catch (e) {
      setNotifError(String(e.message || e))
    }
  }

  async function logout() {
    try {
      await fetch('https://account.fipai.cn/api/auth/logout/', {
        method: 'POST', credentials: 'include',
      })
    } catch (_) {}
    window.location.href = 'https://home.fipai.cn/login'
  }

  if (!user) return null
  const display = user.display_name || user.name || user.username || '用户'
  const email = user.email || ''

  return (
    <header className="h-16 bg-white border-b border-slate-200 px-6 flex items-center justify-between flex-shrink-0 relative">
      <div className="flex items-center gap-3">
        <img
          src={`${import.meta.env.BASE_URL}branding/agenticorcha-logomark.svg`}
          alt=""
          width={32}
          height={32}
          className="w-8 h-8 rounded-lg"
        />
        <span className="text-lg font-semibold tracking-tight">AgenticOrcha</span>
        <span className="text-xs bg-brand-50 text-brand-700 border border-brand-100 px-2 py-0.5 rounded font-semibold">Console</span>
      </div>
      <div className="flex items-center gap-3" ref={ref}>
        {/* ── 搜索：真的能搜（打 /api/v1/search） ── */}
        <button
          onClick={() => setSearchOpen((v) => !v)}
          className="w-9 h-9 rounded-lg text-slate-500 hover:bg-slate-100 grid place-items-center"
          aria-label="搜索"
          title="搜索智能体 / 技能 / 资源 / 任务"
        >
          <i className="fa-solid fa-search" />
        </button>
        {searchOpen && (
          <div
            className="absolute top-14 right-6 bg-white border border-slate-200 rounded-lg shadow-lg p-3 w-[26rem] z-50"
            onClick={(e) => e.stopPropagation()}
          >
            <form onSubmit={runSearch} className="flex gap-2">
              <input
                autoFocus
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="搜智能体 / 技能 / 知识库 / 数据集 / 任务"
                className="flex-1 px-3 py-1.5 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200"
              />
              <button type="submit" disabled={searching}
                      className="px-3 py-1.5 text-sm bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg">
                {searching ? '…' : '搜索'}
              </button>
            </form>
            {searchError && (
              <div className="mt-2 text-xs text-red-600">搜索失败:{searchError}</div>
            )}
            {results && results.length === 0 && !searchError && (
              <div className="mt-3 text-xs text-slate-400">没有匹配的结果</div>
            )}
            {results && results.length > 0 && (
              <ul className="mt-2 max-h-72 overflow-y-auto divide-y divide-slate-100">
                {results.map(hit => (
                  <li key={`${hit.kind}-${hit.id}`}>
                    <button onClick={() => goto(hit)}
                            className="w-full text-left px-1 py-2 hover:bg-slate-50 flex items-center gap-2">
                      <span className="text-[10px] text-slate-400 w-10 shrink-0">
                        {KIND_LABEL[hit.kind] || hit.kind}
                      </span>
                      <span className="text-sm text-slate-800 truncate flex-1">{hit.name || hit.id}</span>
                      {hit.dataSource === 'DEMO' && <DemoDataChip />}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        {/* ── 通知：红点是真未读数（演示通知不计） ── */}
        <button
          onClick={() => { setNotifOpen((v) => !v); if (!notifOpen) loadNotifications() }}
          className="w-9 h-9 rounded-lg text-slate-500 hover:bg-slate-100 grid place-items-center relative"
          aria-label="通知"
        >
          <i className="fa-solid fa-bell" />
          {unread > 0 && (
            <span className="absolute -top-0.5 -right-0.5 bg-brand-500 text-white text-[10px] font-bold min-w-[18px] h-[18px] px-1 rounded-full grid place-items-center">
              {unread > 99 ? '99+' : unread}
            </span>
          )}
        </button>
        {notifOpen && (
          <div
            className="absolute top-14 right-14 bg-white border border-slate-200 rounded-lg shadow-lg p-3 w-[24rem] z-50 text-sm"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between mb-2">
              <span className="font-semibold text-slate-800">通知</span>
              {unread > 0 && (
                <button onClick={markAllRead} className="text-xs text-brand-600 hover:underline">
                  全部标为已读
                </button>
              )}
            </div>
            {notifError && (
              <div className="text-xs text-red-600 mb-2">加载失败:{notifError}</div>
            )}
            {!notifError && notifications.length === 0 && (
              <div className="text-xs text-slate-400 py-2">暂无通知</div>
            )}
            <ul className="max-h-72 overflow-y-auto divide-y divide-slate-100">
              {notifications.map(n => (
                <li key={n.id} className="py-2 flex items-start gap-2">
                  <span className={`mt-1 w-1.5 h-1.5 rounded-full shrink-0 ${
                    n.read || n.dataSource === 'DEMO' ? 'bg-slate-200' : 'bg-brand-500'}`} />
                  <div className="min-w-0 flex-1">
                    <div className="text-slate-800 text-sm flex items-center gap-1.5">
                      <span className="truncate">{n.title || '—'}</span>
                      {n.dataSource === 'DEMO' && <DemoDataChip />}
                    </div>
                    {n.desc && <div className="text-xs text-slate-500 truncate">{n.desc}</div>}
                    {n.time && <div className="text-[10px] text-slate-400">{n.time}</div>}
                  </div>
                </li>
              ))}
            </ul>
          </div>
        )}

        <button
          onClick={() => setOpen((v) => !v)}
          className="w-9 h-9 rounded-full bg-slate-100 text-slate-600 font-semibold text-xs grid place-items-center hover:bg-slate-200"
          title={display + (email ? ' · ' + email : '')}
        >
          {initial(display)}
        </button>
        {open && (
          <div
            className="absolute top-14 right-6 bg-white border border-slate-200 rounded-lg shadow-lg p-3 min-w-[220px] z-50 text-sm text-slate-800"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="font-semibold">{display}</div>
            {email && <div className="text-slate-500 text-xs mt-0.5">{email}</div>}
            <div className="text-slate-400 text-[10px] mt-0.5">tenant: {user.tenant_id || '-'}</div>
            <hr className="my-2 border-slate-100" />
            <a href="https://home.fipai.cn" className="block py-1 hover:text-brand-700">个人主页</a>
            <a href="https://account.fipai.cn/api/auth/profile/" target="_blank" rel="noopener" className="block py-1 hover:text-brand-700">账号设置</a>
            <button onClick={logout} className="block w-full text-left py-1 text-red-600 hover:text-red-700">退出登录</button>
          </div>
        )}
      </div>
    </header>
  )
}
