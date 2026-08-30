package com.nxin.chatbot.schedule.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.common.utils.uuid.UUID;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.common.constants.Constants;
import lombok.extern.slf4j.Slf4j;

/**
 * 从实例快照装配 {@link WebhookVo}，落实方案 <b>§11.2.1</b> 与 <b>§18.1</b> 硬规则。
 */
@Slf4j
public final class ScheduleWebhookAssembler {

    private ScheduleWebhookAssembler() {
    }

    /**
     * <ol>
     *   <li>解析/合并 {@code payload_json} 后，显式移除来源侧 {@code conversationId} / {@code conversation_id}，防与执行侧结果会话混用。</li>
     *   <li>将 {@code questionId} 置为 {@code -1}，再按与 {@code ConversationChatChannelServiceImpl} 相同规则生成新轮次（新会话/新问题 ID）。</li>
     *   <li>{@code boId} 与执行人、{@code code} 与数字人快照对齐；标题按「任务名-yyyyMMdd」在有 {@code def.taskName} 时统一覆盖设置。</li>
     * </ol>
     */
    public static WebhookVo buildForExecution(ScheduleTaskInstance instance, ScheduleTaskDef def) {
        String raw = instance.getPayloadJson();
        JSONObject o;
        if (StringUtils.isBlank(raw)) {
            o = new JSONObject();
        } else {
            o = JSON.parseObject(raw);
        }
        // 来源会话 ID 仅作审计，不得进入本次 WebhookVo.conversationId
        o.remove("conversationId");
        o.remove("conversation_id");
        WebhookVo vo = o.toJavaObject(WebhookVo.class);
        if (vo == null) {
            vo = new WebhookVo();
        }
        vo.setConversationId(instance.getResultConversationId());
        vo.setQuestionId(instance.getTraceId());
        if (instance.getExecutorUserId() != null) {
            vo.setBoId(String.valueOf(instance.getExecutorUserId()));
        }
        if (StringUtils.isNotBlank(instance.getDigitalHumanCode())) {
            vo.setCode(instance.getDigitalHumanCode());
        } else if (def != null && StringUtils.isNotBlank(def.getDigitalHumanCode())) {
            vo.setCode(def.getDigitalHumanCode());
        }
        vo.setType(3);
        if (instance.getSystemId() != null) {
            vo.setSystemId(String.valueOf(instance.getSystemId()));
        } else if (def != null && def.getSystemId() != null) {
            vo.setSystemId(String.valueOf(def.getSystemId()));
        } else {
            vo.setSystemId(o.containsKey("systemId") ? o.getString("systemId") : "1");
        }
        vo.setMessageChannel(MessageChannel.CHAT_BOT.getCode());
        long time = System.currentTimeMillis();
        String qid = vo.getQuestionId();
        if (qid == null || qid.isBlank()) {
            vo.setQuestionId(Constants.PREFIX_OF_QUESTION_ID + UUID.randomUUID().toString().replaceAll("-", ""));
            vo.setCreateTime(String.valueOf(time));
        }
        if (StringUtils.isBlank(vo.getCreateTime())) {
            vo.setCreateTime(String.valueOf(time));
        }
        if (StringUtils.isEmpty(vo.getConversationId())) {
            vo.setConversationId(Constants.PREFIX_OF_CONVERSATION_ID + UUID.randomUUID().toString().replaceAll("-", ""));
        }
        vo.setMessageRound(vo.getConversationId());
        vo.setConversationType(ConversationType.TASK.getCode());
        vo.setSender(vo.getQuestionId());
        if (def != null && StringUtils.isNotBlank(def.getTaskName())) {
            if (vo.getMessages() == null) {
                vo.setMessages(new Messages());
            }
            vo.getMessages().setTitle(def.getTaskName());
        }
        applyFactoryKeyToPayload(o, vo);
        stripStaleDatasetToken(vo);
        return vo;
    }

    private static void stripStaleDatasetToken(WebhookVo vo) {
        if (vo == null || StringUtils.isBlank(vo.getMsgInput())) {
            return;
        }
        try {
            JSONObject msg = JSON.parseObject(vo.getMsgInput());
            msg.remove("datasetToken");
            vo.setMsgInput(msg.toJSONString());
        } catch (RuntimeException ignored) {
            // keep original msgInput
        }
    }

    /**
     * 按 {@link com.nxin.chatbot.rasa.vo.WebhookVo#getFactoryKey()} 根据 {@code systems}+{@code factoryId} 整理厂级字段名，
     * 将「厂级 key → factoryId」写入根级 payload（{@code o}）并合并进 {@code msgInput}，便于通道侧与技能侧同读一套结构。
     */
    private static void applyFactoryKeyToPayload(JSONObject o, WebhookVo vo) {
        if (o == null || vo == null) {
            return;
        }
        String factoryKey = vo.getFactoryKey();
        if (StringUtils.isBlank(factoryKey) || StringUtils.isBlank(vo.getFactoryId())) {
            return;
        }
        o.put(factoryKey, vo.getFactoryId());
        JSONObject msg = new JSONObject();
        if (StringUtils.isNotBlank(vo.getMsgInput())) {
            try {
                msg = JSON.parseObject(vo.getMsgInput());
            } catch (RuntimeException ignored) {
                // msgInput 非 JSON 时不强行合并，避免破坏原串
                return;
            }
        }
        if (!msg.containsKey(factoryKey)) {
            msg.put(factoryKey, vo.getFactoryId());
        }
        vo.setMsgInput(msg.toJSONString());
    }
}
