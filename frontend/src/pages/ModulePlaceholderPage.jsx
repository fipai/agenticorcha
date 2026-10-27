import { Link } from 'react-router-dom'

function ModulePlaceholderPage({ title, description, backTo = '/tasks' }) {
  return (
    <section className="max-w-4xl">
      <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
        <div className="mb-5 flex h-12 w-12 items-center justify-center rounded-xl bg-brand-50 text-brand-600">
          <i className="fas fa-route text-lg" />
        </div>
        <p className="mb-2 text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">
          AgenticOrcha
        </p>
        <h1 className="text-2xl font-semibold text-ink-900">{title}</h1>
        <p className="mt-3 max-w-2xl text-sm leading-6 text-slate-500">{description}</p>
        <div className="mt-6 flex items-center gap-3">
          <Link
            to={backTo}
            className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white transition hover:bg-brand-600"
          >
            返回任务中心
          </Link>
          <span className="text-xs text-slate-400">该模块正在接入原有 Console 能力</span>
        </div>
      </div>
    </section>
  )
}

export default ModulePlaceholderPage
