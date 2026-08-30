package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
public class DigitalHumanAffiliateVo implements Serializable {
    @Serial
    private static final long serialVersionUID = -6470971118761534194L;
    private String businessType;
    private List<DigitalHuman> list;

    public DigitalHumanAffiliateVo() {
    }
    public DigitalHumanAffiliateVo(String businessType, List<DigitalHuman> list) {
        this.businessType = businessType;
        this.list = list;
    }
}
