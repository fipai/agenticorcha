import { useState } from 'react'
import { api } from '../../services/api'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '📤 日志导出'
const DESC = '导出平台审计日志 — CSV / JSON,后端流式生成,大数据量不阻塞浏览器'

export default function AuditExport() {
  const [format, setFormat] = useState('csv')
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const [msgKind, setMsgKind] = useState('info')

  async function run() {
    setBusy(true)
    setMsg('')
    setMsgKind('info')
    try {
      const url = `/api/v1/audit/export?format=${format}`
      const resp = await api.getRaw(url)
      const blob = await resp.blob()
      const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')
      downloadBlob(blob, `audit-logs-${stamp}.${format}`)
      // 数一遍真实条数 —— 只说"已导出"会让人以为文件里有内容。
      const rows = countRows(await blob.text(), format)
      if (rows < 0) {
        setMsg(`✅ 已导出审计日志(${format.toUpperCase()})到下载目录`)
        setMsgKind('success')
      } else if (rows > 0) {
        setMsg(`✅ 已导出审计日志(${format.toUpperCase()})到下载目录,共 ${rows} 条`)
        setMsgKind('success')
      } else {
        setMsg(`⚠️ 导出成功(${format.toUpperCase()}),但审计表当前没有记录,文件里只有表头`)
        setMsgKind('info')
      }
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
          <label className="block text-sm font-medium text-slate-700 mb-1">格式</label>
          <select value={format} onChange={e => setFormat(e.target.value)}
                  className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
            <option value="csv">CSV</option>
            <option value="json">JSON</option>
          </select>
        </div>

        <div className="pt-2 border-t border-slate-100 flex items-center justify-between">
          <span className="text-xs text-slate-500">
            后端流式导出 <code>/api/v1/audit/export?format={format}</code>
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
        数据源:Console PG <code>audit_logs</code> 表(由后端 <code>AuditWriteInterceptor</code>
        捕获所有 <code>/api/v1/*</code> 写操作)。导出的是全量审计轨迹,不支持按数据源或时间窗筛选 ——
        需要筛选请用「平台 → 审计日志」页。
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

/**
 * 统计导出文件里的真实记录数。
 *
 * CSV:每条记录的第一行以 id 列(UUID)开头 —— 值里含换行的字段会被引号包住,
 * 续行不可能以 UUID 开头,所以按 UUID 开头行计数是准的。
 * JSON:顶层数组长度。
 */
function countRows(text, format) {
  try {
    if (format === 'json') {
      const parsed = JSON.parse(text)
      return Array.isArray(parsed) ? parsed.length : 0
    }
    return text.split('\n').filter((line) => UUID_LINE.test(line)).length
  } catch (_) {
    return -1
  }
}

const UUID_LINE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12},/i
