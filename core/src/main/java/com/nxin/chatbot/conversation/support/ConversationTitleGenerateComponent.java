package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.volcengine.ark.runtime.model.responses.common.ResponsesThinking;
import com.volcengine.ark.runtime.model.responses.constant.ResponsesConstants;
import com.volcengine.ark.runtime.model.responses.content.OutputContentItem;
import com.volcengine.ark.runtime.model.responses.content.OutputContentItemText;
import com.volcengine.ark.runtime.model.responses.item.*;
import com.volcengine.ark.runtime.model.responses.request.CreateResponsesRequest;
import com.volcengine.ark.runtime.model.responses.request.ResponsesInput;
import com.volcengine.ark.runtime.model.responses.response.ResponseObject;
import com.volcengine.ark.runtime.service.ArkService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 根据会话种子内容调用豆包生成短标题。
 * <p>配置复用 {@code skill.english.name.generate.channel.id}；未配置时 {@link #suggest} 返回 empty。</p>
 */
@Component
public class ConversationTitleGenerateComponent {

    private static final Logger logger = LoggerFactory.getLogger(ConversationTitleGenerateComponent.class);

    private static final int TITLE_MAX_LEN = 100;

    private static final String SYSTEM_PROMPT = """
            你是会话标题生成助手。根据用户首条内容，生成用于会话列表展示的短标题。
            规则：
            1. 只输出一行标题，不要解释、不要 markdown、不要引号与标点；
            2. 使用名词性短语概括核心诉求，长度约 4～18 个汉字，尽量短；
            3. 不要套话（如「关于」「请问」「帮我看一下」）；
            4. 闲聊则概括主题；无法概括时输出「新会话」；
            5. 不要敏感、违法内容。
            示例：用户问「今天华北外三元猪价怎么走」→ 华北猪价走势
            """;

    @Resource
    private BotChannelService botChannelService;

    @Value("${skill.english.name.generate.channel.id:}")
    private String botChannelId;

    /**
     * 根据种子内容生成会话标题建议值。
     *
     * @return empty=未配置/调用失败/校验不通过；否则为规范化后的标题（≤100）
     */
    public Optional<String> suggest(String seedContent) {
        if (StringUtils.isBlank(seedContent)) {
            return Optional.empty();
        }
        if (StringUtils.isBlank(botChannelId)) {
            logger.debug("[conversation-title] channel id not configured, skip generation");
            return Optional.empty();
        }
        BotChannel botChannel;
        try {
            botChannel = botChannelService.getBotChannelCache(Long.parseLong(botChannelId.trim()));
        } catch (NumberFormatException e) {
            logger.warn("[conversation-title] invalid channel id={}", botChannelId);
            return Optional.empty();
        }
        if (botChannel == null) {
            logger.info("[conversation-title] channel={} not found", botChannelId);
            return Optional.empty();
        }
        String appKey = botChannel.getAppKey();
        String modelName = botChannel.getModelName();
        if (StringUtils.isBlank(appKey) || StringUtils.isBlank(modelName)) {
            logger.debug("[conversation-title] api-key or model not configured, skip generation");
            return Optional.empty();
        }
        ArkService arkService = null;
        try {
            arkService = ArkService.builder().apiKey(appKey.trim()).build();
            String rawText = invokeModel(arkService, seedContent.trim(), modelName);
            if (StringUtils.isBlank(rawText)) {
                logger.warn("[conversation-title] empty model output, seedLen={}", seedContent.length());
                return Optional.empty();
            }
            String normalized = normalize(rawText);
            if (StringUtils.isBlank(normalized)) {
                logger.warn("[conversation-title] normalize empty, raw={}", truncateForLog(rawText));
                return Optional.empty();
            }
            return Optional.of(normalized);
        } catch (RuntimeException e) {
            logger.error("[conversation-title] generate failed, seedLen={}", seedContent.length(), e);
            return Optional.empty();
        } finally {
            if (arkService != null) {
                arkService.shutdownExecutor();
            }
        }
    }

    private String invokeModel(ArkService arkService, String seedContent, String modelName) {
        List<InputItem> systemMessages = new ArrayList<>();
        systemMessages.add(ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_SYSTEM)
                .content(MessageContent.builder().stringValue(SYSTEM_PROMPT).build())
                .build());

        String userText = "对话内容：" + seedContent;
        ItemEasyMessage userMessage = ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_USER)
                .content(MessageContent.builder().stringValue(userText).build())
                .build();

        CreateResponsesRequest request = CreateResponsesRequest.builder()
                .model(modelName.trim())
                .stream(false)
                .input(ResponsesInput.builder()
                        .listValue(systemMessages)
                        .addListItem(userMessage)
                        .build())
                .thinking(ResponsesThinking.builder()
                        .type(ResponsesConstants.THINKING_TYPE_DISABLED)
                        .build())
                .build();

        ResponseObject response = arkService.createResponse(request);
        return extractOutputText(response);
    }

    private String extractOutputText(ResponseObject response) {
        if (response == null || response.getOutput() == null) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (BaseItem item : response.getOutput()) {
            if (!(item instanceof ItemOutputMessage outputMessage) || outputMessage.getContent() == null) {
                continue;
            }
            for (OutputContentItem contentItem : outputMessage.getContent()) {
                if (contentItem instanceof OutputContentItemText textItem
                        && StringUtils.isNotBlank(textItem.getText())) {
                    builder.append(textItem.getText());
                }
            }
        }
        return builder.length() > 0 ? builder.toString() : null;
    }

    /**
     * 去 markdown 包裹、取首行、去引号、trim，截断至 ≤100。
     */
    String normalize(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            text = firstNewline >= 0 ? text.substring(firstNewline + 1) : text.substring(3);
        }
        if (text.endsWith("```")) {
            text = text.substring(0, text.length() - 3);
        }
        text = text.trim().replace('`', ' ').replace('"', ' ').replace('\'', ' ');
        int lineBreak = text.indexOf('\n');
        if (lineBreak >= 0) {
            text = text.substring(0, lineBreak);
        }
        text = text.trim();
        // 去掉首尾常见中英文引号
        text = StringUtils.strip(text, "\"'“”‘’");
        text = text.trim();
        if (text.length() > TITLE_MAX_LEN) {
            text = text.substring(0, TITLE_MAX_LEN);
        }
        return text;
    }

    private static String truncateForLog(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 200 ? text : text.substring(0, 200);
    }
}
