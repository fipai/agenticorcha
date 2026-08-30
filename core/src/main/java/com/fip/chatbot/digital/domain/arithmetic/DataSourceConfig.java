package com.nxin.chatbot.digital.domain.arithmetic;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 数据源
 * @Author: wenyongyuan
 * @Date: 2025/7/25
 **/
@Data
public class DataSourceConfig implements Serializable {
    @Serial
    private static final long serialVersionUID = -7186739916744467345L;


    private Long id;

    /**
     * 数据库连接配置类
     */
    /**
     * 数据库连接名称
     */
    private String name;

    /**
     * 数据库类型（目前仅支持MySQL，值为1）
     */
    private int type;

    /**
     * 数据库主机地址
     */
    private String host;

    /**
     * 数据库端口号
     */
    private int port;

    /**
     * 数据库用户名
     */
    private String userName;

    /**
     * 数据库密码
     */
    private String password;

    /**
     * 数据库名称
     */
    private String db;

    /**
     * 连接描述信息
     */
    private String description;


}