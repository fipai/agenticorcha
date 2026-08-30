package com.nxin.chatbot.llm.kimi.service;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionRequest;
import com.nxin.chatbot.llm.kimi.tools.KimiFile;
import com.nxin.chatbot.llm.kimi.tools.KimiFiles;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import org.springframework.web.multipart.MultipartFile;

public interface KimiService {
    /**
     * kimi-核心对话2 2024-10-22
     *
     * @param webhookVo             webhookVo
     * @param chatCompletionRequest 会话参数
     * @param botChannel            botChannel
     * @param digitalHuman          digitalHuman
     */
    void getAsyncStreamByChatChannel(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman);
    /**
     * kimi-核心对话
     *
     * @param webhookVo             webhookVo
     * @param chatCompletionRequest 会话参数
     * @param botChannel            botChannel
     * @param digitalHuman          digitalHuman
     */
    void asyncChatMessage(WebhookVo webhookVo, ChatCompletionRequest chatCompletionRequest, BotChannel botChannel, DigitalHuman digitalHuman);

    /**
     * 测试kimi 对话
     *
     * @param chatCompletionRequest chatCompletionRequest
     * @return SysResult
     */
    SysResult<?> chatMessage(ChatCompletionRequest chatCompletionRequest);

    /**
     * 上传文件至kimi
     *
     * @param file 文件
     * @param code 数字人code
     */
    SysResult<?> uploadFileToKimi(MultipartFile file, String code);

    /**
     * kimi 文件内容
     *
     * @param id String id
     */
    String getKimiFileContent(String id, String apiKey);

    /**
     * kimi 文件详情
     *
     * @param id String id
     */
    KimiFile getKimiFileDetail(String id, String apiKey);

    /**
     * kimi 文件列表
     */
    KimiFiles getKimiFilesList(String apiKey);

    /**
     * kimi 删除文件
     *
     * @param id String id
     */
    String deleteKimiFile(String id, String apiKey);

    /**
     * kimi 删除数字人绑定的kimi文件
     *
     * @param code 数字人code
     */
    SysResult<?> getHumanKimiFile(String code);
    /**
     * kimi 删除数字人kimi文件
     *
     * @param code  数字人code
     */

    SysResult<?> deleteDigitalHumanKimiFile(String code);
}
