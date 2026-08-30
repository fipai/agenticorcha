package com.nxin.chatbot.digital.enums;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Getter;

/**
 * 数字人绑定通道可启用的对话功能（多选）
 */
@Getter
public enum DigitalHumanChannelFeatureEnum {

    LWSS("lwss", "联网搜索"),
    GLJN("gljn", "关联技能"),
    GLJN_CLAW("gljn_claw", "关联技能_claw"),
    QYSJ("qysj", "企业数据"),
    GLZS("glzs", "关联知识"),
    CYZL("cyzl", "常用指令"),
    WJSC_NXIN("wjsc_nxin", "文件上传"),
    WJSC_CLAW("wjsc_claw", "文件上传_claw");

    private final String code;
    private final String name;

    DigitalHumanChannelFeatureEnum(String code, String name) {
        this.code = code;
        this.name = name;
    }

    public static Set<String> allCodes() {
        return Arrays.stream(values()).map(DigitalHumanChannelFeatureEnum::getCode).collect(Collectors.toSet());
    }

    public static boolean isValidCode(String code) {
        return code != null && allCodes().contains(code);
    }

    public static List<Map<String, String>> toOptionList() {
        return Arrays.stream(values())
                .map(item -> {
                    Map<String, String> row = new LinkedHashMap<>(2);
                    row.put("code", item.getCode());
                    row.put("name", item.getName());
                    return row;
                })
                .toList();
    }
}
