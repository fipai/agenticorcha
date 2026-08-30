package com.nxin.chatbot.digital.domain;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * @Description: 公共号信息
 * @Author: wenyongyuan
 * @Date: 2024/6/13
 **/
@Data
public class PublicAccountParam {

    @NotNull(message = "boId不能为空")
    public Long boId;

    @NotNull(message = "企业id不能为空")
    private Long enterpriseId;
    /**
     * 公众号id
     */
    private List<Long> accountIdList;
}
