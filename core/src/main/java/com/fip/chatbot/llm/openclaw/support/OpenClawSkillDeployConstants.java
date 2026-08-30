package com.nxin.chatbot.llm.openclaw.support;

/**
 * OpenClaw 用户技能下发业务常量（映射表状态、batch operation、锁参数）。
 */
public final class OpenClawSkillDeployConstants {

    /*======== user_openclaw_skill_deploy.deploy_status ========*/

    /** 下发成功，pod 侧与本地记录一致 */
    public static final String DEPLOY_STATUS_READY = "ready";

    /** 已从 pod 删除或期望集合中移除 */
    public static final String DEPLOY_STATUS_DELETED = "deleted";

    /** 最近一次 batch 失败，等待下次触发重试 */
    public static final String DEPLOY_STATUS_FAILED = "failed";

    /*======== 本地 diff 与 last_action ========*/

    /** batch operation：首次下发 */
    public static final String ACTION_ADD = "add";

    /** batch operation：内容变更更新 */
    public static final String ACTION_UPDATE = "update";

    /** batch operation：从 pod 移除技能目录 */
    public static final String ACTION_DELETE = "delete";

    /** diff 判定无需 batch，不写库或仅 debug */
    public static final String ACTION_SKIP = "skip";

    /*======== K8s 网关 /skills/batch 响应 status ========*/

    /** 对方返回：add/update 已成功落盘 */
    public static final String BATCH_STATUS_READY = "ready";

    /** 对方返回：delete 已成功 */
    public static final String BATCH_STATUS_DELETED = "deleted";

    /** 对方返回：add 时 pod 侧目录已存在，本地须对齐为 ready 后由 diff 走 update */
    public static final String BATCH_STATUS_EXISTED = "existed";

    /*======== 用户级 Redis 锁（{@link com.nxin.chatbot.common.redis.RedisLock}）========*/

    /** 抢锁等待时间（毫秒）；0 表示不等待，拿不到立即跳过 */
    public static final int USER_LOCK_WAIT_MS = 0;

    /** 锁持有过期时间（毫秒），防止死锁 */
    public static final int USER_LOCK_EXPIRE_MS = 60_000;

    /*======== batch 与 sync 闸门（固定，不经 Apollo）========*/

    /** 用户 pod 内技能根目录 */
    public static final String SKILLS_PATH = "/home/node/.openclaw/workspace/skills";

    /** 单次 POST /skills/batch 条数上限 */
    public static final int BATCH_SIZE = 100;

    /** 上次全 skip 后用户级冷却秒数 */
    public static final int COOLDOWN_SECONDS = 120;

    /** 同一会话 conversationId 最少 sync 间隔秒数 */
    public static final int CONVERSATION_SYNC_INTERVAL_SECONDS = 1800;

    private OpenClawSkillDeployConstants() {
    }
}
