package com.nxin.common.enums;

/**
 * redis缓存数据类型枚举
 *
 * @author wenyongyuan
 */
public enum CacheType {
    /**
     * 类型
     */
    STRING("string", 1),
    LIST("list", 2),
    HASH("hash", 3),
    SET("set", 4),
    SORT_SET("zset", 5);

    /**
     * 类型名称
     */
    private final String name;

    /**
     * type
     */
    private final int type;

    CacheType(String name, int type) {
        this.name = name;
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public int getType() {
        return type;
    }

    /**
     * 通过type获取name
     *
     * @param cacheType
     * @return
     */
    public static String getNameByType(int cacheType) {
        for (CacheType value : CacheType.values()) {
            if (value.getType() == cacheType) {
                return value.getName();
            }
        }
        return null;
    }
}
