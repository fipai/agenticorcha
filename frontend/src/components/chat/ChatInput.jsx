import { useState, useEffect, useRef } from 'react'
import { cn } from '../../utils/cn'
import CustomSelect from '../common/CustomSelect'
import Button from '../common/Button'

const skillOptions = [
  { value: 'sql-query', label: 'SQL 查询' },
  { value: 'weekly-report', label: '周报生成' },
  { value: 'email', label: '邮件发送' },
  { value: 'code-interpreter', label: '代码解释器' },
  { value: 'rag-search', label: 'RAG 检索' },
  { value: 'sentiment', label: '舆情分析' },
]

const resourceOptions = [
  { value: 'product-manual', label: '产品手册 v2.1' },
  { value: 'sales-data', label: '销售数据集' },
  { value: 'gmv-metric', label: 'GMV 指标' },
]

function ChatInput({
  onSend,
  streaming = false,
  onStop,
  selectedSkill = '',
  onSkillChange,
  selectedResource = '',
  onResourceChange,
}) {
  const [message, setMessage] = useState('')
  const textareaRef = useRef(null)

  // 自动聚焦
  useEffect(() => {
    if (!streaming) {
      textareaRef.current?.focus()
    }
  }, [streaming])

  // 调整 textarea 高度
  useEffect(() => {
    const textarea = textareaRef.current
    if (textarea) {
      textarea.style.height = 'auto'
      textarea.style.height = Math.min(textarea.scrollHeight, 200) + 'px'
    }
  }, [message])

  const handleSend = () => {
    if (!message.trim() || streaming) return
    onSend?.({
      content: message.trim(),
      skill: selectedSkill,
      resource: selectedResource,
    })
    setMessage('')
  }

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      handleSend()
    }
  }

  return (
    <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-md">
      {/* Header */}
      <div className="flex items-center gap-2 mb-3">
        <i className="fas fa-robot text-primary text-lg" />
        <span className="font-medium">今天想让我帮你做什么？</span>
      </div>

      {/* Textarea */}
      <textarea
        ref={textareaRef}
        id="chatInput"
        className={cn(
          'w-full border border-slate-200 rounded-xl p-3 text-sm resize-none min-h-20 outline-none',
          'focus:border-primary focus:ring-2 focus:ring-primary/20 transition-all',
          streaming && 'opacity-70'
        )}
        placeholder="输入你的问题，或描述你想完成的任务..."
        value={message}
        onChange={(e) => setMessage(e.target.value)}
        onKeyDown={handleKeyDown}
        disabled={streaming}
      />

      {/* Bottom Row */}
      <div className="flex flex-wrap items-center gap-3 mt-3">
        {/* Skill Select */}
        <CustomSelect
          options={skillOptions}
          value={selectedSkill}
          onChange={onSkillChange}
          placeholder="选择技能"
        />

        {/* Resource Select */}
        <CustomSelect
          options={resourceOptions}
          value={selectedResource}
          onChange={onResourceChange}
          placeholder="选择资源"
        />

        {/* 快捷提示 */}
        {!streaming && !message && (
          <span className="text-xs text-slate-400 hidden sm:inline">
            按 Enter 发送，Shift + Enter 换行
          </span>
        )}

        {/* Send Button */}
        {streaming ? (
          <Button variant="danger" className="ml-auto" onClick={onStop}>
            <i className="fas fa-stop" />
            停止
          </Button>
        ) : (
          <Button className="ml-auto" onClick={handleSend} disabled={!message.trim()}>
            <i className="fas fa-paper-plane" />
            发送
          </Button>
        )}
      </div>
    </div>
  )
}

export default ChatInput
