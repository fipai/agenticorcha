package com.nxin.chatbot.digital.domain;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.format.annotation.DateTimeFormat;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * @Description: StageHistoryParam 请求参数
 * @Author: wenyongyuan
 * @Date: 2024/3/21
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class StageHistoryParam extends PageInfo implements Serializable {

    private Long boId;

    private String humanName;

    private String userName;

    private Long groupId;

    private Long enterpriseId;

    private Long factoryId;

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date startDay;

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date endDay;

    @Serial
    private static final long serialVersionUID = 1711003970L;
}
