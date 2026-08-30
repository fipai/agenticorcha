package com.nxin.chatbot.digital.domain.param;

import com.nxin.common.entity.PageInfo;
import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

@Data
@EqualsAndHashCode(callSuper = true)
public class ReplyTimingStatisticParam extends PageInfo implements Serializable {

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date startDay;
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date endDay;
    private Integer systemId;
    private String humanCode;
    private Long userId;
    private String entryPoint;
    private String messageChannel;
    private String channelSource;
    private String channelImpl;
    private String channelName;
    private String sseChannel;
    private String firstEvent;
    private String endEvent;
    private Integer roleType;
    private Integer minTotalMs;
    private Integer minFirstWaitMs;
    private Integer minPreChannelMs;
    private Integer timingStatus;
    private Integer rankLimit;

    /**
     * 耗时明细分页排序字段：id / totalMs / firstWaitMs / preChannelMs
     */
    private String orderByColumn;

    /**
     * 耗时明细分页排序方向：true 倒序，false 正序
     */
    private Boolean sortDesc;

    @Serial
    private static final long serialVersionUID = 1L;
}
