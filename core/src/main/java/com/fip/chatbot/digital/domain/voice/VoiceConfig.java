package com.nxin.chatbot.digital.domain.voice;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 音频设置表
 * voice_config
 */
@Data
public class VoiceConfig implements Serializable {
    /**
     * 主键id
     */
    private Long id;

    /**
     * 数据类型：1-百度, 2-微软，3-阿里云
     */
    private Integer voiceType;

    /**
     * 度小美(百度) 云溪(微软) 国栋(阿里云)
     */
    private String voiceName;

    /**
     * app_config
     */
    private String appConfig;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建者
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新者
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = -8971548802411369932L;
}