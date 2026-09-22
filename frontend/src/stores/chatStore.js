import { create } from 'zustand'
import { persist } from 'zustand/middleware'

export const useChatStore = create(
  persist(
    (set, get) => ({
      // 对话列表
      conversations: [],
      currentConversationId: null,

      // 消息列表 (conversationId -> messages[])
      messages: {},

      // 加载状态
      streaming: false,
      streamingId: null,

      // 添加消息
      addMessage: (conversationId, message) => {
        const { messages } = get()
        const convMessages = messages[conversationId] || []
        set({
          messages: {
            ...messages,
            [conversationId]: [...convMessages, message],
          },
        })
      },

      // 追加消息内容（流式更新）
      appendMessageContent: (conversationId, messageId, content) => {
        const { messages } = get()
        const convMessages = messages[conversationId] || []
        set({
          messages: {
            ...messages,
            [conversationId]: convMessages.map((msg) =>
              msg.id === messageId ? { ...msg, content: msg.content + content } : msg
            ),
          },
        })
      },

      // 创建新对话
      createConversation: (title = '新对话') => {
        const id = `conv-${Date.now()}`
        set((state) => ({
          conversations: [{ id, title, createdAt: new Date().toISOString() }, ...state.conversations],
          currentConversationId: id,
          messages: {
            ...state.messages,
            [id]: [],
          },
        }))
        return id
      },

      // 选择对话
      selectConversation: (id) => set({ currentConversationId: id }),

      // 设置流式状态
      setStreaming: (streaming, id = null) => set({ streaming, streamingId: id }),

      // 删除对话
      deleteConversation: (id) => {
        const { messages, conversations, currentConversationId } = get()
        const newMessages = { ...messages }
        delete newMessages[id]
        set({
          messages: newMessages,
          conversations: conversations.filter((c) => c.id !== id),
          currentConversationId: currentConversationId === id ? null : currentConversationId,
        })
      },

      // 清空当前对话消息
      clearCurrentMessages: () => {
        const { currentConversationId, messages } = get()
        if (currentConversationId) {
          set({
            messages: {
              ...messages,
              [currentConversationId]: [],
            },
          })
        }
      },

      // 重置
      reset: () => set({ conversations: [], currentConversationId: null, messages: {}, streaming: false }),
    }),
    {
      name: 'agenticorcha-chat', // localStorage key
      partialize: (state) => ({
        conversations: state.conversations,
        messages: state.messages,
        currentConversationId: state.currentConversationId,
      }),
    }
  )
)
