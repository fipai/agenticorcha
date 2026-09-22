function Loading({ className = '', text = '加载中...' }) {
  return (
    <div className={`flex items-center justify-center py-12 ${className}`}>
      <div className="text-center">
        <i className="fas fa-spinner fa-spin text-3xl text-slate-400 mb-3" />
        <p className="text-slate-500">{text}</p>
      </div>
    </div>
  )
}

function Empty({ text = '暂无数据' }) {
  return (
    <div className="flex items-center justify-center py-12 text-slate-400">
      <div className="text-center">
        <i className="fas fa-inbox text-4xl mb-3 opacity-50" />
        <p>{text}</p>
      </div>
    </div>
  )
}

function Error({ message = '加载失败', onRetry }) {
  return (
    <div className="flex items-center justify-center py-12 text-red-500">
      <div className="text-center">
        <i className="fas fa-exclamation-circle text-4xl mb-3" />
        <p className="mb-2">{message}</p>
        {onRetry && (
          <button
            onClick={onRetry}
            className="text-primary hover:underline text-sm"
          >
            点击重试
          </button>
        )}
      </div>
    </div>
  )
}

export { Loading, Empty, Error }
