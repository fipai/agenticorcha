package com.nxin.chatbot.action.enums;

public enum AlarmSendResultDescEnum {
    NO_ENTERPRISE_INFO("对不起，暂未查询到您的企业信息，无法发送。"),
    DAY_LIMIT("对不起，该猪场每日发送预警消息次数已达上限，无法发送。"),
    NO_ALARM("您的猪场运行良好，没有预警信息，无需发送。"),
    NO_USER("对不起，您没有设置对应的发送人员，无法发送，请先去猪联网设置预警人员。"),
    SEND_SUCCESS("预警短信已发送。");

    private final String name;

    AlarmSendResultDescEnum(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}

