package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.HumanAppearance;
import com.nxin.chatbot.digital.domain.voice.VoiceConfig;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 数字人外形设置
 * human_appearance
 */
@Data
public class HumanAppearanceParam implements Serializable {

    /**
     * 数字人id
     */
    private Long humanId;
    /**
     * 头像地址
     */
    private String portraitUrl;

    /**
     * 3D形象类型 1:3D形象 2:视频文件 3:推流
     */
    private Integer imageType;

    /**
     * 形象地址
     */
    private String imageUrl;

    /**
     * 图片类型形象地址
     */
    private String pictureUrl;
    /**
     * web端3D形象地址
     */
    private String webVirtualImgUrl;

    /**
     * app端3D形象地址
     */
    private String appVirtualImgUrl;

    /**
     * 推流类型形象地址
     */
    private String pushImgUrl;

    /**
     * 背景地址
     */
    private String backgroundUrl;

    /**
     * 封面图地址（可选，空串表示未配置）
     */
    private String coverUrl;

    /**
     * 颜色list
     */
    private List<HumanAppearance> appearanceList;


    /**
     * 声音配置选项
     */
    private List<VoiceConfig> voiceConfigList;

    private Integer voiceType;

    private Long voiceId;


    @Serial
    private static final long serialVersionUID = 1216200972317647105L;
}