package com.fip.chatbot.common.usercenter;

import lombok.Data;

@Data
public class UserArchive {
    private Long id;
    private String realName;
    private String nickName;
    private String loginName;
    private String image;
}
