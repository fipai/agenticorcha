package com.nxin.chatbot.digital.domain;

import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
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
