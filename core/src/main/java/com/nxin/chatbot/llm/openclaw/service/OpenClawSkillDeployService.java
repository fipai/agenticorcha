package com.nxin.chatbot.llm.openclaw.service;

import com.nxin.chatbot.llm.openclaw.vo.OpenClawSkillDeploySyncPayload;

/**
 * OpenClaw 用户标准技能增量下发（本地 diff + K8s batch）。
 */
public interface OpenClawSkillDeployService {

    /**
     * 同步触发来源。
     */
    enum SyncTrigger {
        /** 每条发问（pot 已就绪），立即 sync；进行中抢锁失败则丢弃 */
        CHAT_MESSAGE,
        /** pod 回调首次就绪，旁路会话间隔与用户 cooldown */
        POT_FIRST_READY
    }

    /**
     * 异步触发用户技能同步（不阻塞对话线程）。
     *
     * @param systemId       系统 id
     * @param userId         用户 boId
     * @param groupId        权限 groupId
     * @param enterpriseId   企业 id；企业功能树模式下不可为 null
     * @param isFarm         是否场级，可为 null
     * @param conversationId 会话 id
     * @param trigger        触发类型
     * @param humanId        当前数字人 id；非空时 merge 绑定技能
     */
    void syncForUserAsync(Integer systemId, Long userId, Long groupId, Long enterpriseId, Boolean isFarm,
        String conversationId, SyncTrigger trigger, Long humanId);

    /**
     * 持用户锁执行全量 sync（diff + batch + 写闸门快照）。
     *
     * @param payload 同步上下文（含 userId、groupId、trigger 等）
     */
    void executeFullSync(OpenClawSkillDeploySyncPayload payload);
}
