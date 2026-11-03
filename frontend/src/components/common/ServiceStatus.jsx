import { useServiceStatus } from '../../hooks/useServiceStatus'

// 只展示生产环境真实部署、且探针真实打到对应进程的服务。
// Agent Gateway(:8081) 生产没有部署,列出来只会是一盏永远不灭的假绿灯。
function ServiceStatus() {
  const { unified, directllm, checking } = useServiceStatus()

  if (checking) {
    return (
      <div className="flex items-center gap-2 text-sm text-slate-400">
        <i className="fas fa-spinner fa-spin" />
        <span>检测服务状态...</span>
      </div>
    )
  }

  const services = [
    { name: 'Unified', ok: unified },
    { name: 'DirectLLM', ok: directllm },
  ]

  const allOk = services.every((s) => s.ok)
  const someOk = services.some((s) => s.ok)

  return (
    <div className="flex items-center gap-3 text-xs">
      <span
        className={`flex items-center gap-1 px-2 py-1 rounded-full ${
          allOk
            ? 'bg-emerald-50 text-emerald-600'
            : someOk
            ? 'bg-amber-50 text-amber-600'
            : 'bg-red-50 text-red-600'
        }`}
      >
        <span
          className={`w-1.5 h-1.5 rounded-full ${
            allOk ? 'bg-emerald-500' : someOk ? 'bg-amber-500' : 'bg-red-500'
          }`}
        />
        {allOk ? '服务正常' : someOk ? '部分服务' : '服务异常'}
      </span>
      <div className="flex gap-2">
        {services.map((s) => (
          <span
            key={s.name}
            className={`${s.ok ? 'text-emerald-600' : 'text-slate-400'}`}
            title={`${s.name}: ${s.ok ? '正常' : '不可达'}`}
          >
            {s.name}
          </span>
        ))}
      </div>
    </div>
  )
}

export default ServiceStatus
