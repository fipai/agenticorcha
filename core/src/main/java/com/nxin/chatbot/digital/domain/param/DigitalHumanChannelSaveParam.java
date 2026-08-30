package com.nxin.chatbot.digital.domain.param;

import com.alibaba.fastjson2.JSONObject;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 数字人通道绑定全量保存入参
 */
@Data
public class DigitalHumanChannelSaveParam implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private List<DigitalHumanChannelItem> channels;

    @Data
    public static class DigitalHumanChannelItem implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private Long botId;

        private Boolean defaultType;

        private Integer sort;

        private String modelName;

        /** 模型来源类型：1-官方模型 2-AI中台 3-自建模型 */
        private Integer modelType;

        private String appKey;

        /** 启用功能 code 多选 */
        private List<String> featureCodes;

        /** 扩展配置 JSON 对象，如 {"code":"4565132"} */
        private JSONObject extConfig;
    }
}
