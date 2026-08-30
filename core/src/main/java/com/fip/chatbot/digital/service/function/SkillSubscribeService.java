package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.SkillSubscribeCommandParam;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeQueryParam;
import com.nxin.chatbot.digital.vo.SkillSubscribeCountVo;
import com.nxin.chatbot.digital.vo.SkillSubscribeStatusVo;
import com.nxin.common.entity.SysResult;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 技能订阅（与权限中心开通无关）：明细写入、汇总计数、是否已订判断。
 */
public interface SkillSubscribeService {

    SysResult<?> subscribe(Long operatorBoId, SkillSubscribeCommandParam param);

    SysResult<?> unsubscribe(Long operatorBoId, SkillSubscribeCommandParam param);

    SkillSubscribeStatusVo getSubscribeStatus(Long userId, SkillSubscribeQueryParam param);

    List<SkillSubscribeStatusVo> batchSubscribeStatus(Long userId, SkillSubscribeQueryParam param);

    SkillSubscribeCountVo getSubscribeCount(Long skillId);

    List<SkillSubscribeCountVo> batchSubscribeCount(List<Long> skillIds);

    /**
     * 当前用户是否已有任意有效订阅（先读 Redis 正缓存，未命中再查库并回填缓存）。
     */
    boolean hasAnyActiveSubscriptionCached(Long userId, Long enterpriseId, Long groupId);

    /**
     * 批量订阅（单事务）；已订或校验失败项跳过，返回成功写入/激活条数。
     */
    int batchSubscribeSkills(Long operatorBoId, Long enterpriseId, Long groupId, Collection<Long> skillIds);

    /**
     * 候选 skill_id 与用户有效订阅求交集：用户全量订阅 id 走 Redis 缓存，内存 intersect（企业树∩订阅高频路径）。
     */
    Set<Long> intersectActiveSubscribedSkillIdsCached(Long userId, Long enterpriseId, Long groupId,
        Collection<Long> candidateSkillIds);
}
