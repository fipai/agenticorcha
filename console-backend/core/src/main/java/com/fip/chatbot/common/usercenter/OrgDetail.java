package com.fip.chatbot.common.usercenter;

import lombok.Data;

@Data
public class OrgDetail {
    private Long id;
    private String idStr;
    private String name;
    private String shortName;
    private String orgType;
    private long groupId;
    private String groupName;
}
