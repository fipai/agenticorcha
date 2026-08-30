package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.enums.DigitalHumanChannelFeatureEnum;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 通道绑定功能 code 编解码与校验
 */
public final class DigitalHumanChannelFeatureSupport {

    private DigitalHumanChannelFeatureSupport() {
    }

    public static List<String> decode(String raw) {
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String code = StringUtils.trimToEmpty(part);
            if (!code.isEmpty() && DigitalHumanChannelFeatureEnum.isValidCode(code)) {
                ordered.add(code);
            }
        }
        return new ArrayList<>(ordered);
    }

    public static String encode(List<String> codes) {
        List<String> normalized = normalize(codes, null);
        if (normalized == null || normalized.isEmpty()) {
            return "";
        }
        return String.join(",", normalized);
    }

    /**
     * @return 规范化后的有序列表；含非法 code 时返回 null
     */
    public static List<String> normalize(List<String> codes, Set<String> invalidCollector) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        Set<String> allowed = DigitalHumanChannelFeatureEnum.allCodes();
        for (String code : codes) {
            String trimmed = StringUtils.trimToEmpty(code);
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!allowed.contains(trimmed)) {
                if (invalidCollector != null) {
                    invalidCollector.add(trimmed);
                }
                return null;
            }
            ordered.add(trimmed);
        }
        return new ArrayList<>(ordered);
    }
}
