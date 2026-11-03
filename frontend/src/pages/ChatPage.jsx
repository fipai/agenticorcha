import { useEffect, useState, useRef } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import Card from '../components/common/Card'
import AgentCard from '../components/common/AgentCard'
import DemoDataChip from '../components/common/DemoDataChip'
import ServiceStatus from '../components/common/ServiceStatus'
import ChatInput from '../components/chat/ChatInput'
import { useAgents, useNotifications } from '../hooks/useData'
import { pendingInitialMessage } from '../services/chatNav'

function ChatPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [showReminder, setShowReminder] = useState(true)
  const [selectedAgentId, setSelectedAgentId] = useState('')
  const requestedAgentId = searchParams.get('agentId') || ''

  const conversationIdRef = useRef(`conv-${Date.now()}`)
  const { data: agents } = useAgents()
  const { data: notifications } = useNotifications()
  // 提醒来自真实的通知表,取最近 3 条未读。接口失败时 notifications 为 null,
  // 整块提醒不渲染 —— 不拿写死的文案补位。
  const reminders = (notifications || []).filter((n) => !n.read).slice(0, 3)

  useEffect(() => {
    if (agents?.length) {
      const requested = agents.find(agent => String(agent.id ?? agent.agentId) === requestedAgentId)
      if (requested) {
        setSelectedAgentId(String(requested.id ?? requested.agentId))
      } else if (!selectedAgentId) {
        setSelectedAgentId(String(agents[0].id ?? agents[0].agentId))
      }
    }
  }, [agents, requestedAgentId, selectedAgentId])

  const handleSend = ({ content }) => {
    const agentId = selectedAgentId || String(agents?.[0]?.id ?? agents?.[0]?.agentId ?? '')
    pendingInitialMessage.value = { content, agentId }
    navigate(`/chat/${conversationIdRef.current}?agentId=${encodeURIComponent(agentId)}`)
  }

  const handleAgentClick = (agent) => {
    const agentId = String(agent.id ?? agent.agentId)
    setSelectedAgentId(agentId)
    setSearchParams({ agentId }, { replace: true })
    document.getElementById('chatInput')?.focus()
  }

  return (
    <div className="min-h-full flex flex-col gap-4">
      {/* 服务状态 */}
      <div className="flex justify-end">
        <ServiceStatus />
      </div>

      {/* 最新提醒 —— 内容来自真实的通知表（未读，最近 3 条），不限「今天」 */}
      {showReminder && reminders.length > 0 && (
        <Card className="bg-gradient-to-r from-orange-50 to-orange-100 border-orange-200">
          <div className="flex items-center justify-between mb-2">
            <div className="flex items-center gap-2">
              <i className="fas fa-bullhorn text-primary" />
              <span className="font-semibold">📌 最新提醒</span>
            </div>
            <div className="flex items-center gap-3">
              <button
                onClick={() => setShowReminder(false)}
                className="text-slate-400 hover:text-slate-600 transition-colors"
              >
                <i className="fas fa-times" />
              </button>
            </div>
          </div>
          {reminders.map((r) => (
            <div key={r.id} className="flex items-start gap-3 py-2 border-b border-orange-200/50 last:border-0">
              <span className="w-2 h-2 rounded-full mt-1.5 shrink-0 bg-primary" />
              <div className="flex-1">
                <div className="font-medium text-sm flex items-center gap-2">
                  {r.title}
                  {r.dataSource === 'DEMO' && <DemoDataChip />}
                </div>
                <div className="text-xs text-slate-500 mt-0.5">{r.desc}</div>
              </div>
              <span className="text-xs text-slate-400 whitespace-nowrap">⏰ {r.time}</span>
            </div>
          ))}
        </Card>
      )}

      {/* 空状态提示 */}
      <div className="flex items-center justify-center text-slate-400 py-8">
        <div className="text-center">
          <i className="fas fa-comment-dots text-5xl mb-4 opacity-40" />
          <p className="text-lg">开始对话吧</p>
          <p className="text-sm mt-1">输入问题并发送，将跳转到独立对话页面</p>
        </div>
      </div>

      {/* 输入框 */}
      <ChatInput
        onSend={handleSend}
      />

      <div className="text-xs text-slate-500 -mt-2">
        当前 Agent：<span className="font-medium text-slate-700">
          {agents?.find(agent => String(agent.id ?? agent.agentId) === String(selectedAgentId))?.name || '未选择'}
        </span>
      </div>

      {/* 常用 Agent */}
      {agents && agents.length > 0 && (
        <div>
          <div className="flex items-center justify-between mb-3">
            <h3 className="font-semibold">📌 常用 Agent</h3>
            <a href="/agents" className="text-primary text-sm hover:underline">查看全部 →</a>
          </div>
          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 gap-4">
            {agents.slice(0, 6).map((agent) => (
              <div key={agent.id} onClick={() => handleAgentClick(agent)}>
                <AgentCard agent={agent} showStatus={false} />
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}

export default ChatPage
