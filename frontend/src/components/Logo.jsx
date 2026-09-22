import { Link } from 'react-router-dom'
import { Logomark } from './Logomark'
import { cn } from '../utils/cn'

const SIZE = {
  sm: { mark: 24, text: 'text-[15px]', sub: 'text-[8px]' },
  md: { mark: 30, text: 'text-[17px]', sub: 'text-[9px]' },
  lg: { mark: 44, text: 'text-[22px]', sub: 'text-[10px]' },
}

/**
 * AgenticOrcha logo — 与 DecisionOps / DataCognis 同族
 *
 * variant:
 *   - 'full'  : mark + wordmark + 可选 sub-badge
 *   - 'mark'  : 只渲染 mark（favicon / avatar 用）
 *   - 'dark'  : mark + wordmark（深底色场景，wordmark 反白）
 */
export function Logo({
  variant = 'full',
  size = 'md',
  to = '/',
  className,
  showBadge = true,
}) {
  const s = SIZE[size]
  const isDark = variant === 'dark'
  const linkClass = cn('flex items-center gap-2.5 shrink-0 group', className)

  if (variant === 'mark') {
    return (
      <Link to={to} className={linkClass} aria-label="AgenticOrcha">
        <Logomark size={s.mark} animated />
      </Link>
    )
  }

  return (
    <Link to={to} className={linkClass} aria-label="AgenticOrcha">
      <Logomark size={s.mark} animated glow={variant === 'dark'} />
      <div className="leading-tight">
        <div
          className={cn(
            'font-semibold tracking-tight',
            s.text,
            isDark ? 'text-white' : 'text-ink-900',
          )}
        >
          Agentic<span className="text-brand-500">Orcha</span>
        </div>
        {showBadge && (
          <div
            className={cn(
              'font-semibold mt-0.5 inline-block rounded-full',
              s.sub,
              isDark
                ? 'bg-white/10 text-white/80 px-2 py-[1px]'
                : 'bg-brand-50 text-brand-700 px-2 py-[1px]',
            )}
          >
            MultiAgent 智能体编排 · v1
          </div>
        )}
      </div>
    </Link>
  )
}