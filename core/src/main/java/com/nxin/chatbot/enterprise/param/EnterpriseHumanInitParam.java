package com.nxin.chatbot.enterprise.param;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 企业数字人开通初始化参数（幂等）。
 * <p>组织字段与 tool-auth 对齐：集团/企业必有，厂级可选。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class EnterpriseHumanInitParam extends EnterpriseBizEnvParam {

    /** 覆盖默认名称；空则用模板名 */
    private String name;
}
