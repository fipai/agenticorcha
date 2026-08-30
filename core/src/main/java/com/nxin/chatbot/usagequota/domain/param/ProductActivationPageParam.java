package com.nxin.chatbot.usagequota.domain.param;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;

/**
 * 产品开通分页查询；分页字段继承 {@link PageInfo}
 *（{@code getPageNum()} 为 SQL offset，{@code getPageIndex()} 为页码）。
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class ProductActivationPageParam extends PageInfo {

    @Serial
    private static final long serialVersionUID = 1L;

    private String scopeType;
    private String scopeId;
    private String productCode;
    private Integer status;
    private Integer isFree;
    private String keyword;
}
