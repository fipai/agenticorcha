package com.nxin.chatbot.action.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 搜索参数
 * @Author: wenyongyuan
 * @Date: 2023/9/13
 **/
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class SearchParams extends ActionsParams implements Serializable {

    @Serial
    private static final long serialVersionUID = 3303162574084499911L;

    /**
     * 定义的rule
     */
    private  Integer rule;


    /**
     * 查询的内容
     */
    private String keyword;


    /**
     * 企业id 大数据默认 2404981（信农猪场）
     */
    private String  enterpriseId;

    /**
     * 用户id
     */
    private String userId;


    private int pageIndex = 1;

    private int pageSize = 10;





}
