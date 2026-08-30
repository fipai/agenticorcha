package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能订阅数汇总表 skill_subscribe_stat。
 * <p>每个 skill_id 一行；仅用户维度：去重用户数 + 有效订阅总行数。</p>
 */
@Data
public class SkillSubscribeStat implements Serializable {
    /** 主键 */
    private Long id;
    /** 技能 id，对应 function_detail.id（库列 skill_id） */
    private Long skillId;
    /** 有效订阅去重用户数（COUNT DISTINCT user_id） */
    private Integer userDedupCount;
    /** 有效订阅行数，不去重（COUNT(*)） */
    private Integer subscribeRowCount;
    /** 汇总更新时间 */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
