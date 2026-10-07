/**
 * Phase P2-A.4 — empty-state placeholder. Two render modes:
 *
 *   <Empty label="暂无 Agent" />
 *   // → centered block
 *
 *   <Empty label="暂无数据" colSpan={5} />
 *   // → <td colSpan=5>…</td> for use inside a <tr>
 */
export function Empty({ label = '暂无数据', colSpan, hint }) {
  if (colSpan !== undefined) {
    return (
      <tr>
        <td colSpan={colSpan} className="text-center text-slate-400 py-10 text-sm">
          {label}
          {hint && <div className="text-xs text-slate-300 mt-1">{hint}</div>}
        </td>
      </tr>
    )
  }
  return (
    <div className="bg-white rounded-xl border border-slate-200 py-12 px-6 text-center">
      <i className="fa-solid fa-inbox text-slate-300 text-3xl mb-2" />
      <div className="text-sm text-slate-400">{label}</div>
      {hint && <div className="text-xs text-slate-300 mt-1">{hint}</div>}
    </div>
  )
}
