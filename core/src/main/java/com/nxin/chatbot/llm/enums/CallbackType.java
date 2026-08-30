package com.nxin.chatbot.llm.enums;

import lombok.Getter;

@Getter
public enum CallbackType {

    START("start", "流式开始"),
    PLUGIN("plugin", "插件生成"),
    REASONING("reasoning", "推理生成"),
    GENERATING("generating", "流式生成"),
    END("end", "流式结束"),
    CAPTION_SEARCH("caption_search", "搜索标记"),
    CAPTION("caption", "标记"),
    REPLY("reply", "回复"),
    COMMAND_REPLY("command_reply", "指令回复"),
    FILE_END("file_end", "文件结束"),
    FINISH("finish", "结束标记"),
    ASYNC_CREATE("async_create","创建异步通道"),
    ASYNC_START("async_start","异步通道完成创建"),
    ASYNC_REPLY("async_reply","异步回复"),
    ASYNC_FINISH("async_finish","异步回复结束"),
    CAPTION_GENERATING("captionGenerating","生成标记目录"),
    CAPTION_REASONING("captionReasoning","生成标记详情"),
    TOOL_CALL("tool_call","工具调用"),
    TOOL_RESULT("tool_result","工具调用结果"),
    TOKEN_USAGE("token_usage", "Token消耗"),
    INJECTED("injected", "智能注入命中"),
    CITATION("citation", "引用出处"),
    FOLLOWUPS("followups", "追问建议"),
    TRUST("trust", "可信度"),
    OPTIONS("options", "数据集澄清"),
    PING("ping", "心跳保活")
    ;


    private final String code;
    private final String name;



    CallbackType(String code, String name) {
        this.code = code;
        this.name = name;
    }

    /**
     * 通过code获取CallbackType枚举
     * 
     * @param code 回调类型代码
     * @return CallbackType枚举，如果未找到则返回null
     */
    public static CallbackType getByCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        for (CallbackType type : values()) {
            if (type.getCode().equals(code)) {
                return type;
            }
        }
        return null;
    }

}
