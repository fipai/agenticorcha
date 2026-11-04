/**
 * 思维链块渲染。
 *
 * `<think_deeply>…</think_deeply>` 是平台统一的思维链标记（FIP 全链路协议，
 * Java 侧 LLMChannel.DEEP_THINK_TAG 是同一个东西）。上游按流式分片发，
 * 原文直接吐给用户就是一串 XML 标签 —— 这里拆出来折叠成「思考过程」，
 * 正文只留答案。
 */

const OPEN_TAG = '<think_deeply>'
const CLOSE_TAG = '</think_deeply>'

/**
 * 把正文拆成「思维链」和「答案」两段。
 *
 * 流式过程中开标签可能先到、闭标签还没到 —— 这时把开标签之后的内容
 * 全部当思维链（尾部不完整，等下一帧补齐）。
 */
export function splitThinking(content) {
  const text = content || ''
  const open = text.indexOf(OPEN_TAG)
  if (open === -1) return { thinking: '', answer: text }

  const close = text.indexOf(CLOSE_TAG, open)
  if (close === -1) {
    return {
      thinking: text.slice(open + OPEN_TAG.length).trim(),
      answer: text.slice(0, open).trim(),
    }
  }
  return {
    thinking: text.slice(open + OPEN_TAG.length, close).trim(),
    answer: (text.slice(0, open) + text.slice(close + CLOSE_TAG.length)).trim(),
  }
}

export default function ThinkingBlock({ content }) {
  const { thinking, answer } = splitThinking(content)

  return (
    <>
      {thinking && (
        <details className="mb-2 rounded-lg border border-slate-200 bg-white/60 px-2.5 py-1.5">
          <summary className="cursor-pointer select-none text-xs text-slate-500 hover:text-slate-700">
            思考过程
          </summary>
          <p
            className="mt-1.5 whitespace-pre-wrap break-words text-xs leading-relaxed text-slate-500"
            data-testid="msg-thinking"
          >
            {thinking}
          </p>
        </details>
      )}
      <p className="whitespace-pre-wrap break-all leading-relaxed" data-testid="msg-answer">
        {answer}
      </p>
    </>
  )
}
