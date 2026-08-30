package com.nxin.chatbot.digital.domain.param;

import java.util.List;
import lombok.Data;

/**
 * 门户技能订阅状态/计数查询入参。
 */
@Data
public class SkillSubscribeQueryParam {
    /** 单技能查询时使用 */
    private Long skillId;
    /** 批量查询时使用，上限见 ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE */
    private List<Long> skillIds;
    /** 企业上下文，ALL_CONTEXT 策略下参与匹配，默认 0 */
    private Long enterpriseId;
    /** 集团上下文，ALL_CONTEXT 策略下参与匹配，默认 0 */
    private Long groupId;
}
