import { useEffect, useState, useRef } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import Card from '../components/common/Card'
import AgentCard from '../components/common/AgentCard'
import ServiceStatus from '../components/common/ServiceStatus'
import ChatInput from '../components/chat/ChatInput'
import { useAgents } from '../hooks/useData'
import { pendingInitialMessage } from '../services/chatNav'

// 今日提醒
const reminders = [
  { type: 'orange', title: '销售周报生成任务', desc: 'Agent「销售分析助手」今日 9:00 定时任务即将执行，请确认数据源已更新。', time: '今日 8:45' },
  { type: 'blue', title: '新版本待审核', desc: 'Agent「竞品分析助手」v3.2 已提交发布申请，请前往后台审核。', time: '1小时前' },
  { type: 'green', title: '系统通知', desc: '模型网关已完成升级，新模型 GPT-5.5 已上线，可前往「技能」中配置使用。', time: '昨天' },
]

const today = new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric' })

function ChatPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [showReminder, setShowReminder] = useState(true)
  const [selectedAgentId, setSelectedAgentId] = useState('')
  const requestedAgentId = searchParams.get('agentId') || ''

  const conversationIdRef = useRef(`conv-${Date.now()}`)
  const { data: agents } = useAgents()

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

      {/* 今日提醒 */}
      {showReminder && (
        <Card className="bg-gradient-to-r from-orange-50 to-orange-100 border-orange-200">
          <div className="flex items-center justify-between mb-2">
            <div className="flex items-center gap-2">
              <i className="fas fa-bullhorn text-primary" />
              <span className="font-semibold">📌 今日提醒</span>
            </div>
            <div className="flex items-center gap-3">
              <span className="text-xs text-slate-500">{today}</span>
              <button
                onClick={() => setShowReminder(false)}
                className="text-slate-400 hover:text-slate-600 transition-colors"
              >
                <i className="fas fa-times" />
              </button>
            </div>
          </div>
          {reminders.map((r, i) => (
            <div key={i} className="flex items-start gap-3 py-2 border-b border-orange-200/50 last:border-0">
              <span
                className={`w-2 h-2 rounded-full mt-1.5 shrink-0 ${
                  r.type === 'orange' ? 'bg-primary' : r.type === 'blue' ? 'bg-blue-500' : 'bg-emerald-500'
                }`}
              />
              <div className="flex-1">
                <div className="font-medium text-sm">{r.title}</div>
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
