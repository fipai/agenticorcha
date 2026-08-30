package com.nxin.chatbot.digital.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;

/**
 * 通道绑定扩展配置 JSON 编解码与校验
 */
public final class DigitalHumanChannelExtConfigSupport {

    public static final String EMPTY_OBJECT_JSON = "{}";

    private DigitalHumanChannelExtConfigSupport() {
    }

    public static JSONObject parse(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new JSONObject();
        }
        Object parsed = JSON.parse(raw.trim());
        if (parsed instanceof JSONObject jsonObject) {
            return jsonObject;
        }
        return null;
    }

    /**
     * @return 规范化 JSON 字符串；非法时返回 null
     */
    public static String normalize(String raw) {
        if (StringUtils.isBlank(raw)) {
            return EMPTY_OBJECT_JSON;
        }
        JSONObject object = parse(raw);
        if (object == null) {
            return null;
        }
        return object.toJSONString();
    }

    public static String normalize(JSONObject extConfig) {
        if (extConfig == null || extConfig.isEmpty()) {
            return EMPTY_OBJECT_JSON;
        }
        return extConfig.toJSONString();
    }
}
