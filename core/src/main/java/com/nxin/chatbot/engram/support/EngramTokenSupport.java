package com.nxin.chatbot.engram.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelRequestBuilder;
import org.springframework.stereotype.Component;

/**
 * 解析 {@code msgInput.datasetToken}，判定 AI 大脑路径。
 */
@Component
public class EngramTokenSupport {

    private final FastChannelRequestBuilder fastChannelRequestBuilder;

    public EngramTokenSupport(FastChannelRequestBuilder fastChannelRequestBuilder) {
        this.fastChannelRequestBuilder = fastChannelRequestBuilder;
    }

    public String resolveDatasetToken(String msgInput) {
        return fastChannelRequestBuilder.resolveUserToken(msgInput);
    }

    public boolean isAiBrainPath(String msgInput) {
        return StringUtils.isNotEmpty(resolveDatasetToken(msgInput));
    }

    public String authorizationHeader(String datasetToken) {
        if (StringUtils.isEmpty(datasetToken)) {
            return null;
        }
        String trimmed = datasetToken.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed;
        }
        return "Bearer " + trimmed;
    }
}
