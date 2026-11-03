/**
 * 演示数据标记。
 *
 * <p>gateway 库里 seed 灌进来的演示数据（智能体 / 技能 / 资源 / 会话 / 任务 /
 * 通知 / 产出物）在列表里和用户真实资产混在一起，不标出来就会被当成真实战绩。
 * 后端在序列化时带 dataSource='DEMO'，凡是展示这类行的位置都要挂上这个标记。
 */
export default function DemoDataChip({ label = '演示数据', title = '平台内置的演示数据，不代表真实业务记录' }) {
  return (
    <span
      className="inline-flex items-center gap-1 px-1.5 h-5 text-[10px] rounded border border-amber-200 bg-amber-50 text-amber-700 shrink-0"
      title={title}
      data-testid="demo-data-chip"
    >
      <i className="fas fa-flask text-[9px]" />
      {label}
    </span>
  )
}
