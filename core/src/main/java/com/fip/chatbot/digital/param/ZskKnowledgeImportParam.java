package com.nxin.chatbot.digital.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
public class ZskKnowledgeImportParam implements Serializable {

    /**
     * 企业ID，0=平台共享库；缺省按 0 写入（兼容单值；字符串避免 JS 精度丢失）
     */
    private String enterpriseId;

    /**
     * 多企业归属；优先于 enterpriseId；缺省 [0]
     */
    private List<String> enterpriseIds;

    /**
     * 与 enterpriseIds 同序的企业全名（绑定快照）
     */
    private List<String> enterpriseNames;

    private List<Item> items;

    @Data
    public static class Item implements Serializable {
        private String businessId;
        private String name;

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Serial
    private static final long serialVersionUID = 1L;
}
