package com.nxin.chatbot.label.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: 类别请求参数
 * @Author: wenyongyuan
 * @Date: 2023/8/11
 **/

@Data
public class CategoryParamDetailVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691744698000L;
    /**
     * 系统id
     */
    private String systemId;

    /**
     * 正反馈
     */
    private List<CategoryDetailVo> activeList ;

    /**
     *负反馈
     */
    private List<CategoryDetailVo> passiveList;

}
