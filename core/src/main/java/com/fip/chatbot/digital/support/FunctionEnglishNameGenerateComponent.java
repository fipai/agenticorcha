package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.utils.business.FunctionEnglishNameUtils;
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
import java.util.regex.Pattern;

/**
 * 根据技能名称与描述，调用豆包模型生成 {@code function_detail.english_name} 建议值。
 * <p>配置项：{@code chatbot.skill.english-name.api-key}、{@code model}；未配置时 {@link #suggest} 返回 empty。</p>
 */
@Component
public class FunctionEnglishNameGenerateComponent {

    @Resource
    private BotChannelService botChannelService;

    private static final Logger logger = LoggerFactory.getLogger(FunctionEnglishNameGenerateComponent.class);

    private static final Pattern NON_KEBAB_CHARS = Pattern.compile("[^a-z-]+");
    private static final Pattern MULTI_HYPHEN = Pattern.compile("-+");

    private static final String SYSTEM_PROMPT = """
            你是技能英文标识命名助手。根据用户提供的技能中文名称与描述，生成一个 kebab-case 英文标识。
            规则：
            1. 仅使用小写英文字母与中划线，不得包含数字、中文或其他特殊符号；
            2. 单词与单词之间用中划线连接，不要使用下划线；
            3. 长度不超过 50 字符；
            4. 语义贴近技能用途，简洁可读；
            5. 只输出一行标识本身，不要解释、不要 markdown、不要引号。
            示例：名称「猪场出栏分析」→ pig-slaughter-analysis
            """;

    @Value("${skill.english.name.generate.channel.id:}")
    private String botChannelId;

    /**
     * 根据名称与描述生成 englishName 建议值。
     *
     * @return empty=未配置/调用失败/校验不通过；否则为已通过 {@link FunctionEnglishNameUtils} 的值
     */
    public Optional<String> suggest(String name, String description) {
        if (StringUtils.isBlank(name)) {
            return Optional.empty();
        }
        if (StringUtils.isBlank(botChannelId)) {
            return Optional.empty();
        }
        BotChannel botChannel = botChannelService.getBotChannelCache(Long.parseLong(botChannelId));
        if (null == botChannel) {
            logger.info("suggest() channel={} not found", botChannelId);
            return Optional.empty();
        }
        String appKey = botChannel.getAppKey();
        String modelName = botChannel.getModelName();
        if (StringUtils.isBlank(appKey) || StringUtils.isBlank(modelName)) {
            logger.debug("[english-name] api-key or model not configured, skip generation");
            return Optional.empty();
        }
        ArkService arkService = null;
        try {
            // 1) 组装 prompt 并同步调用豆包
            arkService = ArkService.builder().apiKey(appKey.trim()).build();
            String rawText = invokeModel(arkService, name.trim(), StringUtils.defaultString(description).trim(), modelName);
            if (StringUtils.isBlank(rawText)) {
                logger.warn("[english-name] empty model output, name={}", name);
                return Optional.empty();
            }
            // 2) 规范化并校验
            String normalized = normalize(rawText);
            Optional<String> validateErr = FunctionEnglishNameUtils.validate(normalized);
            if (validateErr.isPresent()) {
                logger.warn("[english-name] validate failed, name={}, raw={}, msg={}", name, rawText, validateErr.get());
                return Optional.empty();
            }
            return Optional.of(normalized);
        } catch (RuntimeException e) {
            logger.error("[english-name] generate failed, name={}", name, e);
            return Optional.empty();
        } finally {
            if (arkService != null) {
                arkService.shutdownExecutor();
            }
        }
    }

    private String invokeModel(ArkService arkService, String name, String description, String modelName) {
        List<InputItem> systemMessages = new ArrayList<>();
        systemMessages.add(ItemEasyMessage.builder()
            .role(ResponsesConstants.MESSAGE_ROLE_SYSTEM)
            .content(MessageContent.builder().stringValue(SYSTEM_PROMPT).build())
            .build());

        String userText = "技能名称：" + name + "\n技能描述：" + (StringUtils.isNotBlank(description) ? description : "无");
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
     * 将模型输出规范为 kebab-case：去包裹符、小写、非法字符替换为中划线。
     */
    private String normalize(String raw) {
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
        text = text.trim().toLowerCase().replace('_', '-').replace(' ', '-');
        text = NON_KEBAB_CHARS.matcher(text).replaceAll("-");
        text = MULTI_HYPHEN.matcher(text).replaceAll("-");
        text = StringUtils.strip(text, "-");
        return text;
    }
}
