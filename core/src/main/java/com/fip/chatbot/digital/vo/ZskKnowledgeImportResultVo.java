package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Data
public class ZskKnowledgeImportResultVo implements Serializable {

    private int successCount;
    private int skipCount;
    private List<Failure> failures = new ArrayList<>();

    @Data
    public static class Failure implements Serializable {
        private String businessId;
        private String reason;

        public Failure() {
        }

        public Failure(String businessId, String reason) {
            this.businessId = businessId;
            this.reason = reason;
        }

        @Serial
        private static final long serialVersionUID = 1L;
    }

    @Serial
    private static final long serialVersionUID = 1L;
}
