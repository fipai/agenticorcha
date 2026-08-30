package com.nxin.chatbot.digital.cache;

import com.nxin.chatbot.digital.domain.DigitalHuman;

public interface CommandCacheService {

    /**
     * 删除缓存
     *
     * @param groupId
     */
    void deleteSingleGroupCache(Long groupId);

    /**
     * 删除指令分类缓存
     */
    void deleteAllGroupCache();

    /**
     * 删除指令缓存
     */
    void deleteAllCommandCache();


    /**
     *通过digitalHuman
     * @param digitalHuman
     */
    void deleteCacheByHuman(DigitalHuman digitalHuman);

    /**
     * 附属数字人变化删除对应缓存
     * @param mainHumanCode
     */
    void deleteCacheByAffiliate(String mainHumanCode);
}
