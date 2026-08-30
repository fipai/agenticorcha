package com.nxin.chatbot.digital.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: export mindset type 请求参数
 * @Author: wenyongyuan
 * @Date: 2024/04/28 14:23:27
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class ExpertMindsetTypeParam extends ExpertMindsetType implements Serializable {


    @Serial
    private static final long serialVersionUID = 1697010538000L;

}


