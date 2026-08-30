package com.fip.chatbot.digital.domain;

import com.fip.chatbot.conversation.domain.ChatMessageToken;
import com.fip.chatbot.label.domain.UserFeedback;
import com.fip.chatbot.llm.domain.ChatStageDetail;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: 返回结果
 * @Author: wenyongyuan
 * @Date: 2024/3/21
 **/
@Data
public class StageHistoryResultVo implements Serializable {

    private ChatStageDetail question;

    private List<ChatStageDetail> captionList;


    private List<ChatMessageToken> tokenList;

    private ChatStageDetail reply;


    private List<UserFeedback> feedbackList;

    @Serial
    private static final long serialVersionUID = 1711003970L;
}
