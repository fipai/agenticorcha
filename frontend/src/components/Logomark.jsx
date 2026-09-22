import { cn } from '../utils/cn'

/**
 * AgenticOrcha 视觉签名
 *
 * 设计语言（与 DecisionOps / DataCognis 同族）：
 * - 圆角方形 mark + 深色 → 琥珀渐变
 * - 白色主笔画 + 单点琥珀强调
 * - 32×32 viewBox，rx=8
 *
 * 视觉隐喻：中心节点 = 编排器（Orchestrator），外围三节点 = 被编排的 Agent。
 * 琥珀点 = 当前活跃 Agent（执行中的"领奏"）。
 *
 * Props:
 * - size: 边长（px）
 * - className: 容器样式
 * - glow: 是否叠加琥珀辉光（Hero 区用）
 * - animated: 是否启用 gradient-pan 动画
 */
export function Logomark({
  size = 28,
  className,
  glow = false,
  animated = true,
}) {
  const gradId = `lm-ao-${size}-${Math.random().toString(36).slice(2, 8)}`
  return (
    <div
      className={cn('relative inline-flex shrink-0', className)}
      style={{ width: size, height: size }}
    >
      {glow && (
        <div
          className="absolute inset-0 rounded-[28%] bg-brand-500/30 blur-2xl"
          aria-hidden
        />
      )}
      <svg
        width={size}
        height={size}
        viewBox="0 0 32 32"
        className="relative drop-shadow-sm"
        aria-label="AgenticOrcha"
      >
        <defs>
          <linearGradient id={gradId} x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stopColor="#0B1220" />
            <stop offset="0.55" stopColor="#1F2937" />
            <stop offset="1" stopColor="#FF7A1A" />
            {animated && (
              <animate
                attributeName="x1"
                values="0;1;0"
                dur="8s"
                repeatCount="indefinite"
              />
            )}
          </linearGradient>
        </defs>
        {/* 圆角方形底 */}
        <rect width="32" height="32" rx="8" fill={`url(#${gradId})`} />

        {/* 编排连接线：center → 三个 agent */}
        <g
          stroke="white"
          strokeOpacity="0.55"
          strokeWidth="1.2"
          strokeLinecap="round"
          fill="none"
        >
          <path d="M16 16 L10 9" />
          <path d="M16 16 L22 10" />
          <path d="M16 16 L16 24" />
        </g>

        {/* 三个 agent 节点（白圈） */}
        <g fill="white">
          <circle cx="10" cy="9" r="1.8" />
          <circle cx="16" cy="24" r="1.8" />
        </g>

        {/* 活跃 agent：右上角琥珀强调点 */}
        <circle cx="22" cy="10" r="2.1" fill="#FF7A1A" />

        {/* 中心编排器 */}
        <circle cx="16" cy="16" r="2.5" fill="white" />
      </svg>
    </div>
  )
}