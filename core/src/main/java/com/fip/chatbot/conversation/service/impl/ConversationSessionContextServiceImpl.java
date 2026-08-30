package com.nxin.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.service.ConversationSessionContextService;
import com.nxin.chatbot.rasa.support.WebhookMsgInputSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 从 {@code chat_message_history} 读取最近轮次，在 {@code appendSessionContentType=1} 时注入 ZXH2 请求。
 */
@Slf4j
@Service
public class ConversationSessionContextServiceImpl implements ConversationSessionContextService {

    private static final int MAX_HISTORY_ROWS = 10;
    private static final String LAST_MESSAGE_TYPE_HUMAN = "human";
    private static final String ROLE_USER = "user";

    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;

    @Override
    public JSONArray buildUserChatsPrefix(WebhookVo webhookVo) {
        if (webhookVo == null
                || StringUtils.isEmpty(webhookVo.getConversationId())
                || !WebhookMsgInputSupport.shouldInjectSessionContext(webhookVo)) {
            return new JSONArray();
        }
        try {
            List<ChatMessageHistory> rowsDesc = chatMessageHistoryDao.selectRecentByConversationIdDesc(
                    webhookVo.getConversationId(), webhookVo.getQuestionId(), MAX_HISTORY_ROWS);
            List<ChatMessageHistory> selected = collectUntilHumanLastMessage(rowsDesc);
            JSONArray prefix = new JSONArray();
            for (ChatMessageHistory row : selected) {
                appendUserHistoryContent(prefix, row.getContent());
            }
            log.info("[session-context] conversationId={}, questionId={}, historyRows={}, messageCount={}",
                    webhookVo.getConversationId(), webhookVo.getQuestionId(), selected.size(), prefix.size());
            return prefix;
        } catch (RuntimeException e) {
            log.warn("[session-context] load failed, conversationId={}, questionId={}, msg={}",
                    webhookVo.getConversationId(), webhookVo.getQuestionId(), e.getMessage());
            return new JSONArray();
        }
    }

    /**
     * 在已按 id 倒序（新→旧）的列表上选取：
     * <ol>
     *   <li>遇 {@code last_message_type=human} 立即停止，<strong>不纳入</strong>该条</li>
     *   <li>否则纳入，最多 {@link #MAX_HISTORY_ROWS} 条</li>
     *   <li>返回时间正序（旧→新）</li>
     * </ol>
     */
    private List<ChatMessageHistory> collectUntilHumanLastMessage(List<ChatMessageHistory> rowsDesc) {
        if (rowsDesc == null || rowsDesc.isEmpty()) {
            return Collections.emptyList();
        }
        List<ChatMessageHistory> selectedDesc = new ArrayList<>();
        for (ChatMessageHistory row : rowsDesc) {
            if (row == null) {
                continue;
            }
            if (isHumanLastMessage(row)) {
                break;
            }
            selectedDesc.add(row);
            if (selectedDesc.size() >= MAX_HISTORY_ROWS) {
                break;
            }
        }
        if (selectedDesc.isEmpty()) {
            return Collections.emptyList();
        }
        List<ChatMessageHistory> selectedAsc = new ArrayList<>(selectedDesc);
        Collections.reverse(selectedAsc);
        return selectedAsc;
    }

    private static boolean isHumanLastMessage(ChatMessageHistory row) {
        return row != null && LAST_MESSAGE_TYPE_HUMAN.equalsIgnoreCase(row.getLastMessageType());
    }

    /** 补录场景以用户问题为主，原样使用 history {@code content} 中 {@code role=user} 条目。 */
    private static void appendUserHistoryContent(JSONArray prefix, String contentJson) {
        if (StringUtils.isEmpty(contentJson)) {
            return;
        }
        JSONArray content;
        try {
            content = JSONArray.parseArray(contentJson);
        } catch (RuntimeException e) {
            return;
        }
        if (content == null || content.isEmpty()) {
            return;
        }
        for (int i = 0; i < content.size(); i++) {
            JSONObject item = content.getJSONObject(i);
            if (item == null || !ROLE_USER.equalsIgnoreCase(item.getString("role"))) {
                continue;
            }
            if (StringUtils.isEmpty(extractText(item).trim())) {
                continue;
            }
            try {
                prefix.add(JSONObject.parseObject(item.toJSONString()));
            } catch (RuntimeException ignored) {
                // 单条 content 异常跳过，不影响其余上下文
            }
        }
    }

    private static String extractText(JSONObject item) {
        Object content = item.get("content");
        if (content == null) {
            return "";
        }
        if (content instanceof String text) {
            return text;
        }
        return String.valueOf(content);
    }
}
