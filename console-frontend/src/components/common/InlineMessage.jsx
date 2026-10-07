/**
 * Phase P2-A.4 — single-line inline notice for success / info / warning after
 * a mutation. Distinct from {@link ErrorState}: this is *informational* and
 * doesn't claim the section is broken. Use {@code kind="success"} (default) /
 * {@code "info"} / {@code "warn"}.
 */
export function InlineMessage({ kind = 'success', children, onDismiss }) {
  const palette = {
    success: 'bg-emerald-50 border-emerald-200 text-emerald-800',
    info:    'bg-sky-50     border-sky-200     text-sky-800',
    warn:    'bg-amber-50   border-amber-200   text-amber-800',
    error:   'bg-red-50     border-red-200     text-red-700',
  }[kind] || 'bg-emerald-50 border-emerald-200 text-emerald-800'
  const icon = {
    success: 'fa-circle-check',
    info:    'fa-circle-info',
    warn:    'fa-triangle-exclamation',
    error:   'fa-triangle-exclamation',
  }[kind] || 'fa-circle-check'

  return (
    <div
      className={`${palette} border rounded-lg px-4 py-2 mb-4 flex items-center justify-between text-sm`}
      role="status"
    >
      <span>
        <i className={`fa-solid ${icon} mr-2`} />
        {children}
      </span>
      {onDismiss && (
        <button
          onClick={onDismiss}
          className="opacity-60 hover:opacity-100"
          aria-label="dismiss"
        >
          <i className="fa-solid fa-xmark" />
        </button>
      )}
    </div>
  )
}
