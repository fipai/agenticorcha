package com.nxin.chatbot.conversation.openim;

import com.nxin.chatbot.common.properties.IMHookProperties;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Optional;

/**
 * 判断 msgInput 是否含 openIm 投递意图，组装最小 ImDeliveryCommand 转发 im-hook；
 * 权限校验、发送者解析与 target 归一化由 open-im（im-hook）侧完成。
 */
@Service
@Slf4j
public class OpenImDeliverySupport {

    private static final int CUSTOM_TYPE_CHATBOT_CALLBACK = 2002;

    @Resource
    private IMHookProperties imHookProperties;

    public Optional<ImDeliveryCommand> buildReplyCommand(WebhookVo webhookVo, String replyText) {
        if (webhookVo == null || StringUtils.isBlank(replyText)) {
            return Optional.empty();
        }
        Optional<OpenImConfig> configOpt = OpenImConfigSupport.parse(webhookVo.getMsgInput());
        if (configOpt.isEmpty()) {
            return Optional.empty();
        }
        OpenImConfig config = configOpt.get();
        ImDeliveryCommand command = new ImDeliveryCommand();
        command.setBizType(config.getBizType());
        command.setBizId(config.getBizId());
        command.setEvent("reply");
        command.setAppId(config.getAppId());
        ImDeliveryCommand.Target target = new ImDeliveryCommand.Target();
        target.setKind(config.getTarget().getKind());
        target.setId(config.getTarget().getId());
        command.setTarget(target);
        ImDeliveryCommand.Payload payload = new ImDeliveryCommand.Payload();
        payload.setText(replyText);
        payload.setTextType(ContentType.MARKDOWN.getCode());
        payload.setQuestionId(webhookVo.getQuestionId());
        payload.setMessageRound(webhookVo.getMessageRound());
        payload.setCustomType(CUSTOM_TYPE_CHATBOT_CALLBACK);
        command.setPayload(payload);
        if (StringUtils.isNotBlank(webhookVo.getBoId())) {
            ImDeliveryCommand.RequestContext requestContext = new ImDeliveryCommand.RequestContext();
            requestContext.setBoId(webhookVo.getBoId().trim());
            command.setRequestContext(requestContext);
        }
        return Optional.of(command);
    }

    public void deliverReplyIfPresent(WebhookVo webhookVo, String replyText) {
        buildReplyCommand(webhookVo, replyText).ifPresent(imHookProperties::sendImDeliveryCommand);
    }
}
