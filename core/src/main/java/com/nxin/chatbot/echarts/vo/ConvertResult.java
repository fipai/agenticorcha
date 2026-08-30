package com.nxin.chatbot.echarts.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 生成结果
 *
 * @author slj
 * @date 2023/12/06 14:15
 **/
@Data
public class ConvertResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 6227734932744885146L;
    private String url;
    private String base64String;

}
