package com.nxin.chatbot.echarts.vo;

import lombok.Data;

/**
 * @Description: echarts tree 信息
 * @Author: wenyongyuan
 * @Date: 2024/1/23
 **/
@Data
public class TreeInfoDto {

    /**
     * 文字最大宽度
     */
    private int maxLength;

    /**
     * node 个数
     */
    private int nodeSize;

    /**
     * 节点层级
     */
    private int nodeLeave;

}
