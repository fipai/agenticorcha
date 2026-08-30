package com.nxin.chatbot.digital.domain.param;

import com.nxin.common.entity.PageInfo;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 开通记录请求参数
 */
@Data
@ToString(callSuper = true)
public class ActivationRecordParam implements Serializable {

    @NotEmpty(message = "数字人ID列表不能为空")
    private List<Long> humanIdList;


    @NotNull(message = "企业ID不能为空")
    private Long enterpriseId;

    @NotNull(message = "功能ID不能为空")
    private Long functionId;


    private Long boId;

    private String userName;

    @Serial
    private static final long serialVersionUID = 1697010538000L;

}


