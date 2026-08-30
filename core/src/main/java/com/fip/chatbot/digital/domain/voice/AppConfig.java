package com.nxin.chatbot.digital.domain.voice;

import lombok.Data;

/**
 * @Description: app config 配置
 * @Author: wenyongyuan
 * @Date: 2024/12/31
 **/

@Data
public class AppConfig {
    /**
     * voiceId（百度）
     */
    private  Integer voiceId;

    /**
     * voiceCode（微软）
     */
    private String voiceCode;

    /**
     * 阿里
     */
    private String voice;

    /**
     * appKey（阿里）
     */
    private String appKey;

    /**
     * secretId（阿里）
     */
    private String accessKeyId;


}
