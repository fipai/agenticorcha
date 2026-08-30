package com.nxin.chatbot.user.domain.param;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2025/5/7
 **/
@Data
public class UserCardConfigVoParam implements Serializable {
    private String humanCode;
    private Long userId;
    private List<Long> userSelectCardList;
}
