package com.nxin.chatbot.common.redis;

import java.util.List;

public interface BusinessRedisService {


    /**
     * 删除功能绑定的技能元数据缓存
     * @param functionIdList
     */
    void removeFunctionSkillMetaInfoCache(List<Long> functionIdList);
}
