package com.nxin.chatbot.digital.support;

import org.apache.commons.lang3.StringUtils;

import java.util.Base64;
import java.util.Optional;

/**
 * 管理端标准技能 tar（process_desc）上传校验。
 */
public final class ProcessDescTarSupport {

    private ProcessDescTarSupport() {
    }

    /**
     * 管理端导入 tar 校验：非空、合法 Base64、体积上限。
     */
    public static Optional<String> validateForManageImport(String processDesc, int maxBytes) {
        if (StringUtils.isBlank(processDesc)) {
            return Optional.of("技能包不能为空");
        }
        String normalized = processDesc.replaceAll("\\s", "");
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException ex) {
            return Optional.of("技能包格式无效");
        }
        if (decoded.length == 0) {
            return Optional.of("技能包不能为空");
        }
        if (decoded.length > maxBytes) {
            return Optional.of("技能包大小不能超过20MB");
        }
        return Optional.empty();
    }
}
