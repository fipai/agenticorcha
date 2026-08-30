package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.event.FunctionSyncDeletePayload;

/**
 * 技能同步第三方（AI Ability）增量推送。
 */
public interface SkillSyncService {

    /**
     * 执行一次增量同步：get-range → 查库 → 批量 push → 写映射表。
     *
     * @param deletePayload 物理删除前快照，非空时额外追加归档项
     */
    void runIncrementalSync(FunctionSyncDeletePayload deletePayload);
}
