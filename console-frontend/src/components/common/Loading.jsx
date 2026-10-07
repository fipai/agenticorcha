/**
 * Phase P2-A.4 — centered loading state. Use while {@link useApi} is fetching
 * a single resource; for table cells prefer {@link Empty} with `loading=true`.
 */
export function Loading({ label = '加载中…', className = '' }) {
  return (
    <div
      className={`text-slate-400 py-8 text-center text-sm ${className}`}
      data-testid="loading"
    >
      <i className="fa-solid fa-spinner fa-spin mr-2" />
      {label}
    </div>
  )
}
