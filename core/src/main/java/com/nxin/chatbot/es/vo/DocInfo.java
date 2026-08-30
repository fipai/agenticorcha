package com.nxin.chatbot.es.vo;

import java.io.Serial;
import java.io.Serializable;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * @author jinxianglong
 */
@Data
@Accessors(chain = true)
public class DocInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = 20230408L;

    private Long id;

    private String url;

    private String answer;
}
