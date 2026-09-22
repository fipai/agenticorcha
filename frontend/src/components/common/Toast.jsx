import { useToastStore } from '../../stores/toastStore'
import { cn } from '../../utils/cn'

const icons = {
  success: 'fa-check-circle',
  error: 'fa-exclamation-circle',
  warning: 'fa-exclamation-triangle',
  info: 'fa-info-circle',
}

const colors = {
  success: 'bg-emerald-50 border-emerald-200 text-emerald-800',
  error: 'bg-red-50 border-red-200 text-red-800',
  warning: 'bg-amber-50 border-amber-200 text-amber-800',
  info: 'bg-blue-50 border-blue-200 text-blue-800',
}

const iconColors = {
  success: 'text-emerald-500',
  error: 'text-red-500',
  warning: 'text-amber-500',
  info: 'text-blue-500',
}

function ToastContainer() {
  const { toasts, remove } = useToastStore()

  if (toasts.length === 0) return null

  return (
    <div className="fixed bottom-4 right-4 z-50 flex flex-col gap-2">
      {toasts.map((toast) => (
        <div
          key={toast.id}
          className={cn(
            'flex items-center gap-3 px-4 py-3 rounded-lg border shadow-lg min-w-72 max-w-96',
            'animate-in slide-in-from-right duration-300',
            colors[toast.type] || colors.info
          )}
        >
          <i className={cn('fas', icons[toast.type] || icons.info, iconColors[toast.type] || iconColors.info)} />
          <span className="flex-1 text-sm">{toast.message}</span>
          <button
            onClick={() => remove(toast.id)}
            className="text-slate-400 hover:text-slate-600 transition-colors"
          >
            <i className="fas fa-times" />
          </button>
        </div>
      ))}
    </div>
  )
}

export { ToastContainer }
