package com.nxin.chatbot.system.domain;


import com.nxin.chatbot.common.utils.StringUtils;

/**
 * 缓存
 *
 * @author slj
 * @date 2022/09/28 15:09
 **/
public class SysCache {
    /**
     * 缓存名称
     */
    private String cacheName = "";

    /**
     * 缓存键名
     */
    private String cacheKey = "";

    /**
     * 缓存内容
     */
    private String cacheValue = "";

    /**
     * 备注
     */
    private String remark = "";

    /**
     * 缓存类型
     */
    private int cacheType;

    /**
     * 缓存类型名称
     */
    public String cacheTypeName;

    public SysCache() {

    }

    public SysCache(String cacheName, String remark, int cacheType) {
        this.cacheName = cacheName;
        this.remark = remark;
        this.cacheType = cacheType;
    }

    public SysCache(String cacheName, String remark, int cacheType, String cacheTypeName) {
        this.cacheName = cacheName;
        this.remark = remark;
        this.cacheType = cacheType;
        this.cacheTypeName = cacheTypeName;
    }

    public SysCache(String cacheName, String cacheKey, String cacheValue) {
        this.cacheName = StringUtils.replace(cacheName, ":", "");
        this.cacheKey = StringUtils.replace(cacheKey, cacheName, "");
        this.cacheValue = cacheValue;
    }

    public String getCacheName() {
        return cacheName;
    }

    public void setCacheName(String cacheName) {
        this.cacheName = cacheName;
    }

    public String getCacheKey() {
        return cacheKey;
    }

    public void setCacheKey(String cacheKey) {
        this.cacheKey = cacheKey;
    }

    public String getCacheValue() {
        return cacheValue;
    }

    public void setCacheValue(String cacheValue) {
        this.cacheValue = cacheValue;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public int getCacheType() {
        return cacheType;
    }

    public void setCacheType(int cacheType) {
        this.cacheType = cacheType;
    }

    public String getCacheTypeName() {
        return cacheTypeName;
    }

    public void setCacheTypeName(String cacheTypeName) {
        this.cacheTypeName = cacheTypeName;
    }
}
