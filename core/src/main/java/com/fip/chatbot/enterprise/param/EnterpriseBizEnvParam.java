package com.nxin.chatbot.enterprise.param;

import lombok.Data;

/**
 * 业务环境参数（签发 BizEnvToken 的入参；与 Home / tool-auth 组织字段对齐）。
 * <p>集团、企业必有；厂级（factoryId + systems）有则传。ID 用字符串避免前端大整数精度丢失。
 */
@Data
public class EnterpriseBizEnvParam {

    private String enterpriseId;
    private String groupId;
    /** 厂级 ID；与 systems 成对 */
    private String factoryId;
    /** 1猪/2鸡/3羊/7兔/8鸭 */
    private Integer systems;
}
