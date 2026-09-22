package com.fip.chatbot.digital.domain;

import com.fip.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author jinxl
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class FdrnAlgorithmQuery extends PageInfo {


    private Long id;

    private String title;

    private String tagName;

    private String type;

}
