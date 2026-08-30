package com.nxin.chatbot.llm.openclaw.support;

/**
 * OpenClaw 技能下发 Redis 键名（多实例共享锁、闸门与旁路快照）。
 */
public final class OpenClawSkillDeployRedisKeys {

    /*======== 并发 ========*/

    /** 用户级全量 sync 串行锁前缀，后缀为 boId */
    public static final String LOCK_PREFIX = "openclaw:skill-deploy:lock:";

    /*======== 高频闸门 ========*/

    /** 会话级 sync 间隔标记前缀，后缀为 conversationId */
    public static final String CONV_SYNC_PREFIX = "openclaw:skill-deploy:conv-sync:";

    /** 用户级冷却标记前缀（上次全 skip 后），后缀为 userId */
    public static final String COOLDOWN_PREFIX = "openclaw:skill-deploy:cooldown:";

    /*======== 强制同步旁路 ========*/

    /** 全局标准技能目录版本号（FunctionChangedEvent 递增） */
    public static final String CATALOG_REV = "openclaw:skill-deploy:catalog-rev";

    /** 用户已对齐的 catalog-rev 快照前缀，后缀为 userId */
    public static final String USER_CATALOG_REV_PREFIX = "openclaw:skill-deploy:user-catalog-rev:";

    /** 权限 functionId 集合快照 hash 前缀，后缀为 userId:groupId */
    public static final String PERM_HASH_PREFIX = "openclaw:skill-deploy:perm-hash:";

    private OpenClawSkillDeployRedisKeys() {
    }

    /** 用户级全量 sync 串行锁 key */
    public static String userLock(long userId) {
        return LOCK_PREFIX + userId;
    }

    /** 会话级 sync 间隔标记 key */
    public static String convSync(String conversationId) {
        return CONV_SYNC_PREFIX + conversationId;
    }

    /** 用户级冷却标记 key（值为上次全 skip 时间戳） */
    public static String cooldown(long userId) {
        return COOLDOWN_PREFIX + userId;
    }

    /** 用户已对齐的 catalog-rev 快照 key */
    public static String userCatalogRev(long userId) {
        return USER_CATALOG_REV_PREFIX + userId;
    }

    /** 权限 functionId 集合 hash 快照 key */
    public static String permHash(long userId, long groupId) {
        return PERM_HASH_PREFIX + userId + ":" + groupId;
    }
}
