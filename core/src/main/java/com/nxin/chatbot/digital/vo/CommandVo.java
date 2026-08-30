package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.Command;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 指令详情vo
 * @Author: wenyongyuan
 * @Date: 2023/8/14
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class CommandVo extends Command implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691983048000L;

    /**
     *分类名称
     */
    private String groupName;


    /**
     * 业务表主键id
     */
    private String businessId;

    /**
     * 业务Id
     */
    private String objectId;

    /**
     * 渲染类型
     */
    private Integer rendererType;


    /**
     * 文字颜色
     */
    private String fontsColor;


    /**
     * 背景颜色
     */
    private String backgroundColor;


    /**
     * 指令分类icon
     */
    private String groupIconUrl;


    /**
     * 属性类型 1:常用指令 2:附属数字人
     */
    private Integer groupPropertyType;

    /**
     * 分类排序
     */
    private Integer groupSort;
}
