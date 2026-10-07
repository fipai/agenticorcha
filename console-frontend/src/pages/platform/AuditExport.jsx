import { useState } from 'react'
import { api } from '../../services/api'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '📤 日志导出'
const DESC = '导出审计 / 运行日志 — CSV / JSON 格式,支持时间窗与来源筛选(P2-2 后端导出)'

const SOURCES = [
  { v: 'sessions',     label: 'Sessions',     desc: '会话列表',       icon: 'fa-comments' },
  { v: 'notifications', label: 'Notifications', desc: '通知消息',      icon: 'fa-bell' },
  { v: 'token_usage',  label: 'Token Usage',  desc: 'Token 用量明细',  icon: 'fa-coins' },
]

export default function AuditExport() {
  const [source, setSource] = useState('sessions')
  const [format, setFormat] = useState('csv')
  const [days, setDays] = useState(7)
  const [limit, setLimit] = useState(50000)
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const [msgKind, setMsgKind] = useState('info')

  async function run() {
    setBusy(true)
    setMsg('')
    setMsgKind('info')
    try {
      // P2-2: 大数据量走后端导出 endpoint,服务端流式生成 CSV/JSON,
      // 避免前端 fetch 5w 行再 encode 卡顿。
      const url = `/api/v1/audit/export/${source}?format=${format}&limit=${limit}`
      const resp = await api.getRaw(url)
      const blob = await resp.blob()
      const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')
      const filename = `${source}-${days ? days + 'd' : 'all'}-${stamp}.${format}`
      downloadBlob(blob, filename)
      setMsg(`✅ 已导出 ${source} 数据(最大 ${limit} 行)到下载目录`)
      setMsgKind('success')
    } catch (e) {
      setMsg(`❌ 导出失败:${e.message || e}`)
      setMsgKind('error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="max-w-3xl space-y-4">
      <div>
        <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
        <p className="text-slate-500 text-sm">{DESC}</p>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 p-6 space-y-5">
        <div>
          <label className="block text-sm font-medium text-slate-700 mb-2">数据源</label>
          <div className="grid grid-cols-3 gap-3">
            {SOURCES.map(opt => (
              <button key={opt.v}
                      onClick={() => setSource(opt.v)}
                      className={`flex items-center gap-3 px-4 py-3 rounded-lg border text-left ${
                        source === opt.v
                          ? 'border-brand-500 bg-brand-50 text-brand-700'
                          : 'border-slate-200 hover:bg-slate-50'
                      }`}>
                <i className={`fa-solid ${opt.icon} text-lg`} />
                <div>
                  <div className="text-sm font-medium">{opt.label}</div>
                  <div className="text-xs text-slate-500">{opt.desc}</div>
                </div>
              </button>
            ))}
          </div>
        </div>

        <div className="grid grid-cols-3 gap-4">
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">时间窗(展示用)</label>
            <select value={days} onChange={e => setDays(Number(e.target.value))}
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
              <option value={1}>近 24 小时</option>
              <option value={7}>近 7 天</option>
              <option value={30}>近 30 天</option>
              <option value={90}>近 90 天</option>
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">行数上限</label>
            <select value={limit} onChange={e => setLimit(Number(e.target.value))}
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
              <option value={1000}>1,000</option>
              <option value={10000}>10,000</option>
              <option value={50000}>50,000</option>
              <option value={200000}>200,000</option>
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">格式</label>
            <select value={format} onChange={e => setFormat(e.target.value)}
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
              <option value="csv">CSV</option>
              <option value="json">JSON</option>
            </select>
          </div>
        </div>

        <div className="pt-2 border-t border-slate-100 flex items-center justify-between">
          <span className="text-xs text-slate-500">
            走后端流式导出 /api/v1/audit/export/{'{table}'}(csv | json)
          </span>
          <button onClick={run} disabled={busy}
                  className="inline-flex items-center gap-2 px-5 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm font-medium">
            {busy
              ? <><i className="fa-solid fa-spinner fa-spin" /> 导出中…</>
              : <><i className="fa-solid fa-download" /> 开始导出</>}
          </button>
        </div>

        {msg && <InlineMessage kind={msgKind}>{msg}</InlineMessage>}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:sessions / notifications / token_usage · 后端流式生成,大数据量不阻塞浏览器。
      </div>
    </div>
  )
}

function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}