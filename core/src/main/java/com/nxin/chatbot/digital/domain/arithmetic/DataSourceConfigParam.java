package com.nxin.chatbot.digital.domain.arithmetic;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 数据源请求参数
 * @Author: wenyongyuan
 * @Date: 2025/7/25
 **/
@EqualsAndHashCode(callSuper = true)
@Data
public class DataSourceConfigParam extends DataSourceConfig implements Serializable {
    @Serial
    private static final long serialVersionUID = -7186739916744467345L;


}