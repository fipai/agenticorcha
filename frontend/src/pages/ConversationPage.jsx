import { useState, useEffect, useRef, useCallback } from 'react'
import { useParams, useNavigate, useSearchParams } from 'react-router-dom'
import Card from '../components/common/Card'
import DemoDataChip from '../components/common/DemoDataChip'
import ChatInput from '../components/chat/ChatInput'
import MessageList from '../components/chat/MessageList'
import { chatWithUnified, extractTextFromSSEData, isSSEEnd } from '../services/api'
import { fetchSessionDetail } from '../services/apiService'
import { pendingInitialMessage } from '../services/chatNav'

function ConversationPage() {
  const { convId } = useParams()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()

  const [messages, setMessages] = useState([])
  const [streaming, setStreaming] = useState(false)
  const [streamController, setStreamController] = useState(null)
  const [sessionTitle, setSessionTitle] = useState('')
  const [sessionDataSource, setSessionDataSource] = useState('')
  const [selectedAgentId, setSelectedAgentId] = useState('')
  const [loadError, setLoadError] = useState(null)

  const initialRef = useRef(null)
  const prevConvIdRef = useRef(null)
  const idCounterRef = useRef(0)
  const [historyLoaded, setHistoryLoaded] = useState(true)

  // 会话切换时重置状态；从 ChatPage 跳转来的会话跳过历史加载（尚未落库）。
  // 用 prevConvIdRef 保证只在 convId 真正变化时重置（StrictMode 双执行时跳过）。
  // 首条消息读自模块级 pendingInitialMessage：刷新页面后模块重建、值被清空，不会重复发送。
  useEffect(() => {
    if (prevConvIdRef.current === convId) return
    prevConvIdRef.current = convId
    setMessages([])
    setStreaming(false)
    setSessionTitle('')
    setSessionDataSource('')
    setLoadError(null)
    const pending = pendingInitialMessage.value || {}
    initialRef.current = pending.content || null
    setSelectedAgentId(pending.agentId || searchParams.get('agentId') || '')
    setHistoryLoaded(!initialRef.current)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [convId])

  // 加载历史消息
  useEffect(() => {
    if (!historyLoaded) return
    let cancelled = false
    fetchSessionDetail(convId)
      .then((detail) => {
        if (cancelled) return
        setSessionTitle(detail.title || '')
        setSessionDataSource(detail.dataSource || '')
        setMessages(
          (detail.messages || []).map((m) => ({
            id: `${m.role}-${m.id}`,
            role: m.role,
            content: m.content || '',
          }))
        )
      })
      .catch((e) => {
        if (!cancelled) setLoadError(e)
      })
    return () => {
      cancelled = true
    }
  }, [convId, historyLoaded])

  const sendMessage = useCallback(
    ({ content, agentId }) => {
      if (streaming) return

      // 会话内自增 id，避免同一毫秒内多条消息碰撞（StrictMode 下曾出现）
      const n = ++idCounterRef.current
      const userMsgId = `msg-${convId}-${n}-user`
      const assistantMsgId = `msg-${convId}-${n}-assistant`

      setMessages((prev) => [
        ...prev,
        { id: userMsgId, role: 'user', content },
        { id: assistantMsgId, role: 'assistant', content: '', loading: true },
      ])
      setStreaming(true)

      const controller = chatWithUnified(
        convId,
        content,
        // 不编造身份：user/group/enterprise 是旧 CHATAPI 通道的概念，
        // 这里没有真实值就不发（123/456/789 是当年 demo 环境的固定值）。
        {},
        {
          agentId: agentId || selectedAgentId || undefined,
          onMessage: (data) => {
            const text = extractTextFromSSEData(data)
            if (text) {
              setMessages((prev) =>
                prev.map((msg) =>
                  msg.id === assistantMsgId
                    ? { ...msg, content: msg.content + text, loading: false }
                    : msg
                )
              )
            }
            if (isSSEEnd(data)) setStreaming(false)
          },
          onError: (error) => {
            console.error('Chat error:', error)
            setMessages((prev) =>
              prev.map((msg) =>
                msg.id === assistantMsgId
                  ? { ...msg, content: `抱歉，发生了错误：${error.message}`, loading: false, error: true }
                  : msg
              )
            )
            setStreaming(false)
          },
          onDone: () => {
            setMessages((prev) =>
              prev.map((msg) =>
                msg.id === assistantMsgId ? { ...msg, loading: false } : msg
              )
            )
            setStreaming(false)
          },
        }
      )

      setStreamController(controller)
    },
    [streaming, convId, selectedAgentId]
  )

  const handleStop = useCallback(() => {
    if (streamController) {
      streamController.abort()
      setMessages((prev) =>
        prev.map((msg) =>
          msg.loading ? { ...msg, loading: false, content: msg.content + '\n[已停止]' } : msg
        )
      )
      setStreaming(false)
    }
  }, [streamController])

  // 从 ChatPage「发送」跳转来的首条消息：读取即清除，只发一次
  // （StrictMode 双执行 effect / streaming 变化引起 identity 变化时均被 initialRef 拦截）。
  useEffect(() => {
    const content = initialRef.current
    if (!content) return
    initialRef.current = null
    const { agentId } = pendingInitialMessage.value || {}
    pendingInitialMessage.value = null
    sendMessage({ content, agentId })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sendMessage, convId])

  return (
    <div className="min-h-full flex flex-col gap-4">
      {/* 会话标题栏 */}
      <div className="flex items-center gap-3">
        <button
          onClick={() => navigate(-1)}
          className="w-8 h-8 rounded-lg bg-white border border-slate-200 flex items-center justify-center text-slate-500 hover:border-primary-border hover:text-primary transition-colors"
          title="返回"
        >
          <i className="fas fa-arrow-left" />
        </button>
        <div className="min-w-0">
          <h2 className="text-lg font-bold truncate flex items-center gap-2">
            {sessionTitle || '对话'}
            {sessionDataSource === 'DEMO' && <DemoDataChip />}
          </h2>
        <p className="text-xs text-slate-500 font-mono truncate">{convId}</p>
        {selectedAgentId && <p className="text-xs text-brand-600">Agent #{selectedAgentId}</p>}
        </div>
        {loadError && <span className="text-xs text-red-500">{loadError.message}</span>}
      </div>

      {/* 消息列表 */}
      <Card className="flex-1 flex flex-col min-h-0 p-0 overflow-hidden">
        <MessageList messages={messages} streaming={streaming} />
      </Card>

      {/* 输入框 */}
      <ChatInput
        onSend={sendMessage}
        streaming={streaming}
        onStop={handleStop}
      />
    </div>
  )
}

export default ConversationPage
