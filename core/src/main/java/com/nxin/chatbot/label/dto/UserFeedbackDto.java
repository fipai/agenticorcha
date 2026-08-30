package com.nxin.chatbot.label.dto;

import com.nxin.chatbot.label.domain.UserFeedback;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * user_feedback 用户反馈
 *
 * @author 文永远
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class UserFeedbackDto extends UserFeedback implements Serializable {


    /**
     * 分段id
     */
    private Long stageListId;


    @Serial
    private static final long serialVersionUID = 1691823866000L;
}