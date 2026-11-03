/**
 * 演示数据标记。
 *
 * 平台内置的 seed 数据(智能体 / 技能 / 资源 / 会话 / 通知 / 触发器)会带
 * `dataSource="DEMO"`。只显示名字和数字会让人当成真实资产 —— 凡是从演示行
 * 渲染出来的条目都要挂上这个标记。
 *
 * 样式基准与 03DecisionOps 的 `DemoDataChip.tsx` 一致。
 */
export function DemoDataChip({ label = '演示数据', hint = '平台内置演示数据，不代表真实业务记录' }) {
  return (
    <span
      className="inline-flex items-center gap-1 px-1.5 h-5 text-[10px] rounded border border-amber-200 bg-amber-50 text-amber-700 shrink-0"
      title={hint}
      data-testid="demo-data-chip"
    >
      <i className="fa-solid fa-flask w-2.5 h-2.5" />
      {label}
    </span>
  )
}

export default DemoDataChip
