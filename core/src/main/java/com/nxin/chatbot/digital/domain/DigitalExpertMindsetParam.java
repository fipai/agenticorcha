package com.nxin.chatbot.digital.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: metabase skills 请求参数
 * @Author: wenyongyuan
 * @Date: 2023/10/11
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class DigitalExpertMindsetParam extends DigitalExpertMindset implements Serializable {


    @Serial
    private static final long serialVersionUID = 1697010538000L;
}
