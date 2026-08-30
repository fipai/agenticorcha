package com.nxin.chatbot.system.vo;

import com.alibaba.fastjson2.annotation.JSONField;
import lombok.Data;

import java.util.List;

/**
 * @author jinxianglong
 */
@Data
public class QlwPermissionMenuListVo {

    /**
     * :0,
     */
    @JSONField(alternateNames = "Order")
    private Integer order;
    /**
     * :"2302271352540000150",
     */
    @JSONField(alternateNames = "NumericalOrder")
    private String numericalOrder;
    /**
     * "https://nfs.nxin.com/qlw-base/202311133612/NX202311133612.jpg",
     */
    @JSONField(alternateNames = "PicName")
    private String picName;
    /**
     * "https://r.t.nxin/dddd?appid=2302271352540000150",
     */
    @JSONField(alternateNames = "Href")
    private String href;
    /**
     * "2302271353380000150",
     */
    @JSONField(alternateNames = "Pid")
    private String pid;

    @JSONField(alternateNames = "Alisa")
    private String alisa;
    /**
     * ":3,
     */
    @JSONField(alternateNames = "Level")
    private Integer level;
    @JSONField(alternateNames = "MobileHref")
    private String mobileHref;
    /**
     * 1
     */
    @JSONField(alternateNames = "Code")
    private Integer code;
    /**
     * "猪场指标"
     */
    @JSONField(alternateNames = "Name")
    private String name;
    @JSONField(alternateNames = "Children")
    private List<QlwPermissionMenuListVo> children;
}