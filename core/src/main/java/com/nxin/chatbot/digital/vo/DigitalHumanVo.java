package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroup;
import com.nxin.chatbot.digital.domain.DigitalSkills;
import com.nxin.chatbot.digital.domain.HumanAppearance;
import com.nxin.chatbot.digital.domain.voice.AppConfig;
import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 数字人 扩展属性及参数类
 *
 * @author slj
 * @date 2023/08/12 13:40
 **/
@Data
@EqualsAndHashCode(callSuper=false)
@ToString(callSuper = true)
public class DigitalHumanVo extends PageInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = -883972258480510222L;
    private String humanCode;
    private Boolean disabled;
    /**
     * 聊天数量
     */
    private Long chatNum;

    /**
     * 指令分组
     */
    private List<DigitalHumanCommandGroup> commandGroupList;

    /**
     * 参数： 指令分类id
     */
    private List<Long> groupIds;

    /**
     * 技能的列表
     */
    private List<DigitalSkills> skillsList;


    /**
     * 版本名称
     */
    private String specificationName;

    /**
     * 版本image url
     */
    private String specificationIconUrl;

    /**
     * 功能列表
     */
    private List<FunctionSimpleDetailVo> functionList;

    /**
     * 集团id
     */
    private Long groupId;

    /**
     * 场id
     */
    private String farmId;

    /**
     * 颜色list
     */
    private List<HumanAppearance> appearanceList;

    /**
     * web端颜色
     */
    private HumanAppearance webAppearance;
    /**
     * app端颜色
     */
    private HumanAppearance appAppearance;

    /**
     * 语音配置的
     */
    private AppConfig appVoiceConfig;

    /**
     * 语音类型
     */
    private Integer voiceType;

    /**
     * 流式回复接口
     */
    private String flowReplyUrl;

     /**
     * 是否选中
     */
    private Boolean selected;

    /**
     * UniSphere 注册后写入 human_external_binding.external_id（binding_type=UniSphere）；未绑定为 null。
     */
    private String uniSphereExternalId;

    /**
     * 绑定的通道列表（Portal 详情等场景返回，非持久化）
     */
    private List<DigitalHumanChannelVo> channels;

    /**
     * 绑定的通道数量（管理端列表等场景返回，非持久化）
     */
    private Integer channelCount;

    /**
     * 归属企业名称（管理端列表填充，非 digital_human 表字段）
     */
    private String enterpriseName;

}
