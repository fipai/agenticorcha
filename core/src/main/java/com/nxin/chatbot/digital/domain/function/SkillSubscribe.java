package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能订阅明细表 skill_subscribe。
 * <p>一行表示：某用户在某企业、某集团上下文下对某技能的订阅；与权限中心开通无关。</p>
 */
@Data
public class SkillSubscribe implements Serializable {
    /** 主键 */
    private Long id;
    /** 技能 id，对应 function_detail.id（库列 skill_id） */
    private Long skillId;
    /** 订阅用户 boId */
    private Long userId;
    /** 企业 id；无上下文时为 0 */
    private Long enterpriseId;
    /** 集团 id；无上下文时为 0 */
    private Long groupId;
    /** 状态：1 有效，0 已取消，见 ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_* */
    private Byte status;
    /** 创建人 boId */
    private Long createBy;
    /** 创建时间 */
    private Date createTime;
    /** 更新人 boId */
    private Long updateBy;
    /** 更新时间 */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
