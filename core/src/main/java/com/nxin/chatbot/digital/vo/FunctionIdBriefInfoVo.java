package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * function 精简信息（仅 id、code、name），用于按分类编码列表等低流量场景；
 * 门户分组树等需附加字段时见 {@link FunctionBriefWithBusinessTypeVo}（继承本类，不重复定义三字段）。
 */
@Data
public class FunctionIdBriefInfoVo implements Serializable {

    @Serial
    private static final long serialVersionUID = -2037957532075536511L;

    private Long id;

    private String code;

    private String name;
}
