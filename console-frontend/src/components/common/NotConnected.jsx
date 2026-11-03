/**
 * 「未接入」占位。
 *
 * 平台没有这个指标的数据源(或者数据源此刻不可用)时,后端字段是 null ——
 * 这里渲染成灰底「未接入」,而不是 0,也不是把上游挂了写成 0。
 *
 * `reason` 会进 title tooltip,说明缺的是哪个数据源。
 */
export function NotConnected({ reason = '该指标暂未接入数据源', inline = false, label = '未接入' }) {
  if (inline) {
    return (
      <span
        className="inline-flex items-center gap-1 px-1.5 h-5 text-[10px] rounded border border-slate-200 bg-slate-50 text-slate-500 shrink-0"
        title={reason}
        data-testid="not-connected"
      >
        <i className="fa-solid fa-plug-circle-xmark w-2.5 h-2.5" />
        {label}
      </span>
    )
  }
  return (
    <div
      className="inline-flex items-center gap-2 px-3 py-2 rounded-lg border border-slate-200 bg-slate-50 text-slate-500 text-sm"
      title={reason}
      data-testid="not-connected"
    >
      <i className="fa-solid fa-plug-circle-xmark" />
      <span>{label}</span>
      <span className="text-xs text-slate-400">{reason}</span>
    </div>
  )
}

export default NotConnected
