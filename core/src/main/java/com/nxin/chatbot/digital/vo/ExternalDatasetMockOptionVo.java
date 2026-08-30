package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 管理端可选「数据集」MOCK 项（待对接真实三方/目录服务后可删除本 VO 或改为真实 DTO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExternalDatasetMockOptionVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 与 function_external_binding.external_id 一致 */
    private String id;

    private String name;

    private String description;
}
