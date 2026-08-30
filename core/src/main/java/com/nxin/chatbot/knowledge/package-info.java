/**
 * 知识库运行时模块：ZSK（WeKnora）召回、msgInput 合并、上下文格式化等。
 * <p>
 * 各 LLM 通道（OpenClaw、Zxh2、FastChannel 等）的知识库能力应通过本模块扩展，
 * 避免在通道实现中散落 HTTP 调用与去重逻辑。
 */
package com.nxin.chatbot.knowledge;
