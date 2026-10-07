/**
 * Phase P2-A.4 — red banner for fetch / action failures. Pass `onRetry` to
 * expose a 重试 button. Use inline above the affected region, not as a modal.
 */
export function ErrorState({ error, onRetry }) {
  return (
    <div
      className="bg-red-50 border border-red-200 text-red-700 p-3 rounded-lg mb-4 flex items-center justify-between"
      role="alert"
      data-testid="error-state"
    >
      <span className="text-sm">
        <i className="fa-solid fa-triangle-exclamation mr-2" />
        {error || '请求失败'}
      </span>
      {onRetry && (
        <button
          onClick={onRetry}
          className="text-sm text-red-700 underline hover:text-red-900"
        >
          重试
        </button>
      )}
    </div>
  )
}
