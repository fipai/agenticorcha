import { useEffect, useRef } from 'react'
import { cn } from '../../utils/cn'
import ThinkingBlock from './ThinkingBlock'

function MessageBubble({ message }) {
  const isUser = message.role === 'user'
  const isLoading = message.role === 'assistant' && message.loading
  const isError = message.error

  return (
    <div className={cn('flex gap-3 mb-4', isUser && 'flex-row-reverse')}>
      {/* Avatar */}
      <div
        className={cn(
          'w-8 h-8 rounded-full flex items-center justify-center shrink-0 text-sm font-semibold',
          isUser ? 'bg-primary text-white' : 'bg-slate-200 text-slate-600'
        )}
      >
        {isUser ? 'U' : 'AI'}
      </div>

      {/* Content */}
      <div
        className={cn(
          'max-w-[70%] rounded-2xl px-4 py-2.5 text-sm',
          isUser
            ? 'bg-primary text-white rounded-tr-sm'
            : isError
            ? 'bg-red-50 text-red-600 rounded-tl-sm'
            : 'bg-slate-100 text-slate-800 rounded-tl-sm'
        )}
      >
        {isLoading ? (
          <span className="flex items-center gap-2 text-slate-500">
            <i className="fas fa-spinner fa-spin" />
            <span>思考中...</span>
          </span>
        ) : (
          <ThinkingBlock content={message.content} />
        )}
      </div>
    </div>
  )
}

function TypingIndicator() {
  return (
    <div className="flex gap-3 mb-4">
      <div className="w-8 h-8 rounded-full bg-slate-200 text-slate-600 flex items-center justify-center text-sm font-semibold shrink-0">
        AI
      </div>
      <div className="bg-slate-100 rounded-2xl rounded-tl-sm px-4 py-3">
        <div className="flex gap-1">
          <span className="w-2 h-2 bg-slate-400 rounded-full animate-bounce" style={{ animationDelay: '0ms' }} />
          <span className="w-2 h-2 bg-slate-400 rounded-full animate-bounce" style={{ animationDelay: '150ms' }} />
          <span className="w-2 h-2 bg-slate-400 rounded-full animate-bounce" style={{ animationDelay: '300ms' }} />
        </div>
      </div>
    </div>
  )
}

function MessageList({ messages = [], streaming = false }) {
  const bottomRef = useRef(null)

  // 自动滚动到底部
  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [messages, streaming])

  if (messages.length === 0 && !streaming) {
    return (
      <div className="flex-1 flex items-center justify-center text-slate-400">
        <div className="text-center">
          <i className="fas fa-comment-dots text-5xl mb-4 opacity-50" />
          <p className="text-lg">开始对话吧</p>
          <p className="text-sm mt-1">输入问题或选择技能开始</p>
        </div>
      </div>
    )
  }

  return (
    <div className="flex-1 overflow-y-auto px-4 py-4">
      {messages.map((msg) => (
        <MessageBubble key={msg.id} message={msg} />
      ))}
      {streaming && <TypingIndicator />}
      <div ref={bottomRef} />
    </div>
  )
}

export default MessageList
