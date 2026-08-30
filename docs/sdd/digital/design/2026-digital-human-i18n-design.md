# 数字人多语言支持方案设计

## 📋 需求概述

### 目标
为数字人详情接口 `/api/portal/v1/digital/human/code/{code}/info` 实现多语言支持，支持以下字段：
- `name` - 数字人名称
- `greetings` - 问候语
- `summary` - 描述

### 设计理念
- **基础信息 = 基础配置**：基础信息Tab中的配置作为基础数据，不强调语言属性
- **多语言配置 = 增量配置**：多语言管理Tab作为增量配置，支持动态添加任意语言版本
- **语言匹配优先级规则**：
  1. 通过请求获取对应语言代码（支持语言变体，如：zh-TW、zh-CN、en-US等）
  2. 通过语言代码匹配多语言表，采用**降级匹配策略**：
     - **精确匹配**：优先匹配完整的语言代码（如：zh-TW）
     - **主语言匹配**：如果精确匹配失败，降级匹配主语言代码（如：zh）
     - **基础信息**：如果都匹配不到，使用基础信息中的字段值
  3. **示例**：请求 `zh-TW` → 优先匹配 `zh-TW` → 匹配不到则匹配 `zh` → 都匹配不到则使用基础信息
- **语言可扩展**：支持动态添加新语言，不限定固定语言种类

### 支持语言（示例）
- 支持任意语言代码（如：zh、en、es、pt、fr、de、ja、ko等）
- 支持语言变体（如：zh-TW、zh-CN、en-US、en-GB等）
- 语言列表可通过系统配置动态管理
- **无需默认语言概念**：基础信息就是基础信息，多语言表是增量配置

---

## 🗄️ 数据库设计

### 方案一：独立多语言表（推荐）

**优势**：
- 结构清晰，易于维护和扩展
- 不影响现有表结构
- 支持灵活的多语言管理
- 便于后续添加新语言

#### 1.1 创建多语言表

**设计说明**：
- ✅ **不需要修改数字人表结构**：完全独立的多语言表，不影响现有表结构
- ✅ **纯增量配置**：多语言表是增量配置，有对应语言就用，没有就用基础信息
- ✅ **优势**：
  - 简化数据库结构，无需额外字段
  - 逻辑清晰：基础信息是基础，多语言是增量
  - 灵活性高：支持任意语言，不限定语言种类
  - 向后兼容：如果多语言表中没有对应语言，直接使用基础信息

```sql
CREATE TABLE `digital_human_i18n` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT 'ID',
  `human_id` bigint unsigned NOT NULL COMMENT '数字人ID',
  `language_code` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '语言代码：支持ISO 639-1语言代码及变体（如：zh、zh-TW、zh-CN、en、en-US等）',
  `name` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '数字人名称（多语言）',
  `greetings` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '问候语（多语言）',
  `summary` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '描述（多语言）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_human_language` (`human_id`, `language_code`),
  KEY `idx_human_id` (`human_id`),
  KEY `idx_language_code` (`language_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数字人多语言表';
```

#### 1.2 使用系统字典表配置语言（推荐方案）

**设计说明**：
- ✅ **复用现有字典表**：使用系统现有的 `sys_dict_data` 表，无需创建新表
- ✅ **统一配置管理**：语言配置与其他字典配置统一管理，便于维护
- ✅ **优势**：
  - 减少数据库表数量，简化系统结构
  - 利用现有字典管理功能，无需额外开发
  - 支持通过字典管理界面动态配置语言

**字典表字段映射**：
- `dict_type` = `'system_language'`：固定值，标识这是语言配置
- `dict_value`：存储语言代码（如：`zh`、`en`、`zh-TW`、`zh-CN`等）
- `dict_label`：存储语言显示名称（如：`中文`、`English`等）
- `remark`：存储本地语言名称（如：`中文`、`English`、`Español`等）
- `dict_sort`：排序字段
- `status`：状态（1-启用，0-禁用）

**初始化语言配置**：

```sql
-- 1. 首先在 sys_dict_type 表中创建语言字典类型（如果不存在）
INSERT INTO `sys_dict_type` (`dict_name`, `dict_type`, `status`, `remark`) 
VALUES ('系统语言', 'system_language', 1, '系统支持的语言列表')
ON DUPLICATE KEY UPDATE `dict_name` = '系统语言';

-- 2. 在 sys_dict_data 表中初始化常用语言
INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `status`, `remark`) VALUES
(1, '中文', 'zh', 'system_language', 1, '中文'),
(2, 'English', 'en', 'system_language', 1, 'English'),
(3, 'Español', 'es', 'system_language', 1, 'Español'),
(4, 'Português', 'pt', 'system_language', 1, 'Português'),
(5, 'Français', 'fr', 'system_language', 1, 'Français'),
(6, 'Deutsch', 'de', 'system_language', 1, 'Deutsch'),
(7, '日本語', 'ja', 'system_language', 1, '日本語'),
(8, '한국어', 'ko', 'system_language', 1, '한국어'),
(11, '中文（繁体）', 'zh-TW', 'system_language', 1, '中文（繁體）'),
(12, '中文（简体）', 'zh-CN', 'system_language', 1, '中文（简体）'),
(13, 'English (US)', 'en-US', 'system_language', 1, 'English (US)'),
(14, 'English (GB)', 'en-GB', 'system_language', 1, 'English (GB)')
ON DUPLICATE KEY UPDATE `dict_label` = VALUES(`dict_label`), `remark` = VALUES(`remark`);

-- 3. 可选：添加语言变体（如果需要）
INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `status`, `remark`) VALUES
(11, '中文（繁体）', 'zh-TW', 'system_language', 1, '中文（繁體）'),
(12, '中文（简体）', 'zh-CN', 'system_language', 1, '中文（简体）'),
(13, 'English (US)', 'en-US', 'system_language', 1, 'English (US)'),
(14, 'English (GB)', 'en-GB', 'system_language', 1, 'English (GB)')
ON DUPLICATE KEY UPDATE `dict_label` = VALUES(`dict_label`), `remark` = VALUES(`remark`);
```

**说明**：
- 语言配置通过系统字典管理界面进行维护，无需手动操作数据库
- 支持动态添加新语言，只需在字典管理中添加新的字典项
- `dict_value` 必须符合 ISO 639-1 标准（2位小写字母）或语言变体格式（如：`zh-TW`）

#### 1.3 数据迁移脚本（可选）

```sql
-- 可选：将现有中文数据迁移到多语言表（作为中文版本的增量配置）
-- 注意：这不是必须的，如果不需要中文版本的多语言配置，可以不执行此脚本
INSERT INTO digital_human_i18n (human_id, language_code, name, greetings, summary)
SELECT 
    id AS human_id,
    'zh' AS language_code,
    name,
    greetings,
    summary
FROM digital_human
WHERE status = 1
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    greetings = VALUES(greetings),
    summary = VALUES(summary);
```

**说明**：
- 此迁移脚本是可选的，不是必须执行
- 如果执行：当请求中文时，会使用多语言表中的中文数据
- 如果不执行：当请求中文时，会使用基础信息中的数据
- 两种方式都可以正常工作，根据实际需求选择

---

## 📐 代码设计

### 2.1 实体类设计

#### 2.1.1 多语言实体

```java
// core/src/main/java/com/nxin/chatbot/digital/domain/DigitalHumanI18n.java
package com.nxin.chatbot.digital.domain;

import lombok.Data;
import java.io.Serializable;
import java.util.Date;

/**
 * 数字人多语言表
 */
@Data
public class DigitalHumanI18n implements Serializable {
    private Long id;
    private Long humanId;
    private String languageCode; // zh, en, es, pt
    private String name;
    private String greetings;
    private String summary;
    private Date createTime;
    private Date updateTime;
    
    private static final long serialVersionUID = 1L;
}
```

#### 2.1.2 扩展 DigitalHuman 实体

```java
// 在 DigitalHuman.java 中添加临时字段（用于返回）
// 注意：不需要添加 defaultLanguage 字段，默认语言通过查询多语言表确定

/**
 * 当前语言代码（不持久化，用于返回）
 */
@Transient
private String currentLanguage;

/**
 * 多语言数据（不持久化）
 */
@Transient
private Map<String, DigitalHumanI18n> i18nData;
```

### 2.2 DAO 层

#### 2.2.1 DigitalHumanI18nDao.java

```java
// core/src/main/java/com/nxin/chatbot/digital/dao/DigitalHumanI18nDao.java
package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.DigitalHumanI18n;
import org.apache.ibatis.annotations.Param;
import tk.mybatis.mapper.common.Mapper;

import java.util.List;

public interface DigitalHumanI18nDao extends Mapper<DigitalHumanI18n> {
    
    /**
     * 根据数字人ID和语言代码查询
     */
    DigitalHumanI18n selectByHumanIdAndLanguage(@Param("humanId") Long humanId, 
                                                  @Param("languageCode") String languageCode);
    
    /**
     * 根据数字人ID查询所有语言数据
     */
    List<DigitalHumanI18n> selectByHumanId(@Param("humanId") Long humanId);
    
    /**
     * 根据数字人ID批量查询（支持多个数字人）
     */
    List<DigitalHumanI18n> selectByHumanIds(@Param("humanIds") List<Long> humanIds);
}
```

#### 2.2.2 MyBatis XML 映射

```xml
<!-- core/src/main/resources/sqlmap/digital/DigitalHumanI18nDao.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="com.nxin.chatbot.digital.dao.DigitalHumanI18nDao">
    
    <resultMap id="BaseResultMap" type="com.nxin.chatbot.digital.domain.DigitalHumanI18n">
        <id column="id" jdbcType="BIGINT" property="id"/>
        <result column="human_id" jdbcType="BIGINT" property="humanId"/>
        <result column="language_code" jdbcType="VARCHAR" property="languageCode"/>
        <result column="name" jdbcType="VARCHAR" property="name"/>
        <result column="greetings" jdbcType="VARCHAR" property="greetings"/>
        <result column="summary" jdbcType="VARCHAR" property="summary"/>
        <result column="create_time" jdbcType="TIMESTAMP" property="createTime"/>
        <result column="update_time" jdbcType="TIMESTAMP" property="updateTime"/>
    </resultMap>
    
    <select id="selectByHumanIdAndLanguage" resultMap="BaseResultMap">
        SELECT id, human_id, language_code, name, greetings, summary, create_time, update_time
        FROM digital_human_i18n
        WHERE human_id = #{humanId} AND language_code = #{languageCode}
    </select>
    
    <select id="selectByHumanId" resultMap="BaseResultMap">
        SELECT id, human_id, language_code, name, greetings, summary, create_time, update_time
        FROM digital_human_i18n
        WHERE human_id = #{humanId}
    </select>
    
    <select id="selectByHumanIds" resultMap="BaseResultMap">
        SELECT id, human_id, language_code, name, greetings, summary, create_time, update_time
        FROM digital_human_i18n
        WHERE human_id IN
        <foreach collection="humanIds" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
    </select>
</mapper>
```

### 2.3 服务层

#### 2.3.1 语言工具类

```java
// core/src/main/java/com/nxin/chatbot/common/utils/LanguageUtils.java
package com.nxin.chatbot.common.utils;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * 语言工具类
 */
public class LanguageUtils {
    
    /** 默认语言（当未指定时使用） */
    public static final String DEFAULT_LANGUAGE = "zh";
    
    /** 常用语言代码（示例，实际应从数据库或配置读取） */
    public static final String[] COMMON_LANGUAGES = {"zh", "en", "es", "pt", "fr", "de", "ja", "ko"};
    
    /**
     * 从请求中获取语言代码
     * 优先级：1. 请求参数 lang  2. Accept-Language 头  3. 默认中文
     */
    public static String getLanguageCode(HttpServletRequest request) {
        // 1. 检查请求参数
        String lang = request.getParameter("lang");
        if (StringUtils.isNotBlank(lang) && isValidLanguage(lang)) {
            return normalizeLanguageCode(lang);
        }
        
        // 2. 检查 Accept-Language 头
        String acceptLanguage = request.getHeader("Accept-Language");
        if (StringUtils.isNotBlank(acceptLanguage)) {
            String extractedLang = extractLanguageFromHeader(acceptLanguage);
            if (isValidLanguage(extractedLang)) {
                return normalizeLanguageCode(extractedLang);
            }
        }
        
        // 3. 默认返回中文
        return DEFAULT_LANGUAGE;
    }
    
    /**
     * 验证语言代码格式是否有效
     * 支持格式：
     * - ISO 639-1：2位小写字母（如：zh、en）
     * - ISO 639-1 + 地区代码：语言代码-地区代码（如：zh-TW、zh-CN、en-US）
     */
    public static boolean isValidLanguage(String lang) {
        if (StringUtils.isBlank(lang)) {
            return false;
        }
        String normalized = normalizeLanguageCode(lang);
        // 匹配：2位小写字母 或 2位小写字母-2位小写字母（如：zh-tw、zh-cn）
        return normalized.matches("^[a-z]{2}(-[a-z]{2})?$");
    }
    
    /**
     * 标准化语言代码（转小写，保留完整格式）
     * 例如：zh-TW -> zh-tw, en-US -> en-us, zh -> zh
     */
    public static String normalizeLanguageCode(String lang) {
        if (StringUtils.isBlank(lang)) {
            return DEFAULT_LANGUAGE;
        }
        return lang.toLowerCase().trim();
    }
    
    /**
     * 提取主语言代码（提取前两位）
     * 例如：zh-TW -> zh, en-US -> en, zh -> zh
     */
    public static String extractMainLanguageCode(String lang) {
        if (StringUtils.isBlank(lang)) {
            return DEFAULT_LANGUAGE;
        }
        String normalized = normalizeLanguageCode(lang);
        if (normalized.length() >= 2) {
            return normalized.substring(0, 2);
        }
        return normalized;
    }
    
    /**
     * 获取语言降级匹配列表
     * 例如：zh-TW -> [zh-TW, zh]
     *      zh-CN -> [zh-CN, zh]
     *      zh -> [zh]
     *      en-US -> [en-US, en]
     */
    public static List<String> getLanguageFallbackList(String languageCode) {
        List<String> fallbackList = new ArrayList<>();
        if (StringUtils.isBlank(languageCode)) {
            fallbackList.add(DEFAULT_LANGUAGE);
            return fallbackList;
        }
        
        String normalized = normalizeLanguageCode(languageCode);
        fallbackList.add(normalized);
        
        // 如果包含连字符（语言变体），添加主语言代码
        if (normalized.contains("-")) {
            String mainLang = extractMainLanguageCode(normalized);
            if (!mainLang.equals(normalized)) {
                fallbackList.add(mainLang);
            }
        }
        
        return fallbackList;
    }
    
    /**
     * 从 Accept-Language 头中提取语言代码
     * 例如：Accept-Language: en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7
     */
    private static String extractLanguageFromHeader(String acceptLanguage) {
        if (StringUtils.isBlank(acceptLanguage)) {
            return null;
        }
        
        // 按逗号分割
        String[] languages = acceptLanguage.split(",");
        if (languages.length > 0) {
            // 取第一个语言代码（优先级最高）
            String firstLang = languages[0].trim();
            // 移除质量值（如 ;q=0.9）
            int semicolonIndex = firstLang.indexOf(';');
            if (semicolonIndex > 0) {
                firstLang = firstLang.substring(0, semicolonIndex);
            }
            return normalizeLanguageCode(firstLang);
        }
        return null;
    }
    
    /**
     * 语言代码转显示名称（从字典表获取，如果不存在则返回代码本身）
     * 
     * 注意：此方法需要注入 SysDictDataDao，建议在 Service 层实现
     * 示例实现：
     * SysDictData dictData = sysDictDataDao.selectEntity(
     *     new SysDictData() {{
     *         setDictType("system_language");
     *         setDictValue(languageCode);
     *         setStatus(true);
     *     }}
     * );
     * return dictData != null ? dictData.getDictLabel() : languageCode.toUpperCase();
     */
    public static String getLanguageDisplayName(String languageCode) {
        // 此方法建议在 Service 层实现，通过 SysDictDataDao 查询字典表
        // 为简化示例，提供常用语言的映射（实际应从字典表查询）
        Map<String, String> languageMap = new HashMap<>();
        languageMap.put("zh", "中文");
        languageMap.put("en", "English");
        languageMap.put("es", "Español");
        languageMap.put("pt", "Português");
        languageMap.put("fr", "Français");
        languageMap.put("de", "Deutsch");
        languageMap.put("ja", "日本語");
        languageMap.put("ko", "한국어");
        
        String normalized = normalizeLanguageCode(languageCode);
        return languageMap.getOrDefault(normalized, normalized.toUpperCase());
    }
    
    /**
     * 获取所有启用的语言列表（从数据库查询）
     */
    public static List<SystemLanguage> getEnabledLanguages() {
        // 从 system_language 表查询 status=1 的语言
        // 这里需要注入 SystemLanguageDao
        // return systemLanguageDao.selectEnabledLanguages();
        return Collections.emptyList();
    }
}
```

#### 2.3.2 服务接口扩展

```java
// 在 DigitalHumanService.java 中添加方法

/**
 * 根据 code 获取数字人详情（支持多语言）
 * @param code 数字人code
 * @param languageCode 语言代码（zh, en, es, pt）
 * @return 数字人详情
 */
DigitalHuman getPortalDigitalHumanByCode(String code, String languageCode);
```

#### 2.3.3 服务实现

```java
// 在 DigitalHumanServiceImpl.java 中实现

@Resource
private DigitalHumanI18nDao digitalHumanI18nDao;

/**
 * 根据 code 获取数字人详情（支持多语言）
 */
@Override
public DigitalHuman getPortalDigitalHumanByCode(String code, String languageCode) {
    // 1. 获取基础数字人信息
    DigitalHuman human = getPortalDigitalHumanByCode(code);
    if (human == null) {
        return null;
    }
    
    // 2. 标准化语言代码
    String normalizedLang = LanguageUtils.normalizeLanguageCode(languageCode);
    
    // 3. 加载多语言数据
    loadI18nData(human, normalizedLang);
    
    return human;
}

/**
 * 加载多语言数据并设置到数字人对象
 * 
 * 语言匹配优先级规则：
 * 1. 精确匹配：优先匹配完整的语言代码（如：zh-TW）
 * 2. 主语言匹配：如果精确匹配失败，降级匹配主语言代码（如：zh）
 * 3. 基础信息：如果都匹配不到，使用基础信息中的字段值
 * 
 * 示例：
 * - 请求 zh-TW → 优先匹配 zh-TW → 匹配不到则匹配 zh → 都匹配不到则使用基础信息
 * - 请求 zh-CN → 优先匹配 zh-CN → 匹配不到则匹配 zh → 都匹配不到则使用基础信息
 * - 请求 zh → 匹配 zh → 匹配不到则使用基础信息
 */
private void loadI18nData(DigitalHuman human, String languageCode) {
    // 1. 获取语言降级匹配列表（如：zh-TW -> [zh-TW, zh]）
    List<String> fallbackList = LanguageUtils.getLanguageFallbackList(languageCode);
    
    DigitalHumanI18n i18n = null;
    String matchedLanguage = null;
    
    // 2. 按优先级尝试匹配
    for (String lang : fallbackList) {
        // 优先从缓存获取
        String cacheKey = RedisConstants.HUMAN_I18N_CACHE + human.getId() + ":" + lang;
        i18n = redisCache.getCacheObject(cacheKey);
        
        if (i18n != null) {
            matchedLanguage = lang;
            break;
        }
        
        // 从数据库查询
        i18n = digitalHumanI18nDao.selectByHumanIdAndLanguage(human.getId(), lang);
        if (i18n != null) {
            matchedLanguage = lang;
            // 缓存查询结果
            redisCache.setCacheObject(cacheKey, i18n, 30, TimeUnit.MINUTES);
            break;
        }
        
        // 缓存null结果，避免重复查询
        redisCache.setCacheObject(cacheKey, null, 30, TimeUnit.MINUTES);
    }
    
    // 3. 如果匹配到多语言数据，使用多语言数据替换基础信息对应字段
    if (i18n != null) {
        if (i18n.getName() != null) {
            human.setName(i18n.getName());
        }
        if (i18n.getGreetings() != null) {
            human.setGreetings(i18n.getGreetings());
        }
        if (i18n.getSummary() != null) {
            human.setSummary(i18n.getSummary());
        }
    }
    // 4. 如果匹配不到，基础信息字段值保持不变（已经是基础信息的值）
    
    // 5. 记录当前语言和匹配到的语言
    human.setCurrentLanguage(languageCode);
    if (matchedLanguage != null) {
        // 可以添加一个字段记录实际匹配到的语言
        // human.setMatchedLanguage(matchedLanguage);
    }
}

/**
 * 批量加载多语言数据（用于列表查询优化）
 */
private void loadI18nDataBatch(List<DigitalHuman> humans, String languageCode) {
    if (humans == null || humans.isEmpty()) {
        return;
    }
    
    List<Long> humanIds = humans.stream()
            .map(DigitalHuman::getId)
            .collect(Collectors.toList());
    
    // 批量查询多语言数据
    List<DigitalHumanI18n> i18nList = digitalHumanI18nDao.selectByHumanIds(humanIds);
    
    // 转换为 Map，key: humanId_languageCode
    Map<String, DigitalHumanI18n> i18nMap = i18nList.stream()
            .collect(Collectors.toMap(
                    i18n -> i18n.getHumanId() + ":" + i18n.getLanguageCode(),
                    i18n -> i18n,
                    (existing, replacement) -> existing
            ));
    
    // 为每个数字人设置多语言数据
    for (DigitalHuman human : humans) {
        // 获取语言降级匹配列表
        List<String> fallbackList = LanguageUtils.getLanguageFallbackList(languageCode);
        
        DigitalHumanI18n i18n = null;
        
        // 按优先级尝试匹配
        for (String lang : fallbackList) {
            String key = human.getId() + ":" + lang;
            i18n = i18nMap.get(key);
            if (i18n != null) {
                break;
            }
        }
        
        // 如果匹配到多语言数据，使用多语言数据替换基础信息对应字段
        if (i18n != null) {
            if (i18n.getName() != null) {
                human.setName(i18n.getName());
            }
            if (i18n.getGreetings() != null) {
                human.setGreetings(i18n.getGreetings());
            }
            if (i18n.getSummary() != null) {
                human.setSummary(i18n.getSummary());
            }
        }
        // 如果匹配不到，基础信息字段值保持不变（已经是基础信息的值）
    }
}
```

### 2.4 控制器层

```java
// 修改 DigitalHumanPortalController.java

/**
 * 6、前台：通过code获取数字人详情询接口（支持多语言）
 *
 * @param request request
 * @param code    数字人code
 * @param lang    语言代码（可选，默认从 Accept-Language 头获取）
 * @return 详情
 */
@GetMapping("human/code/{code}/info")
public SysResult<?> getPortalDigitalHumanByCode(
        HttpServletRequest request, 
        @PathVariable String code,
        @RequestParam(required = false) String lang) {
    Long boId = getLoginUserBoId(request);
    logger.info("用户 {} 查询数字人 code={}, lang={}", boId, code, lang);
    
    // 获取语言代码
    String languageCode;
    if (StringUtils.isNotBlank(lang)) {
        languageCode = LanguageUtils.normalizeLanguageCode(lang);
    } else {
        languageCode = LanguageUtils.getLanguageCode(request);
    }
    
    DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(code, languageCode);
    if (null == human) {
        return SysResult.fail("不存在此数字人");
    }
    
    return SysResult.success(human);
}
```

### 2.5 缓存策略

#### 2.5.1 Redis 缓存键设计

```java
// 在 RedisConstants.java 中添加

/**
 * 数字人多语言缓存前缀
 * 格式：human:i18n:{humanId}:{languageCode}
 */
public static final String HUMAN_I18N_CACHE = "human:i18n:";
```

#### 2.5.2 缓存更新策略

- **读取时**：优先从缓存读取，缓存30分钟
- **更新时**：删除相关缓存
- **批量操作**：支持批量失效

```java
/**
 * 清除数字人多语言缓存
 */
public void clearHumanI18nCache(Long humanId) {
    // 清除该数字人的所有语言缓存（使用通配符）
    String pattern = RedisConstants.HUMAN_I18N_CACHE + humanId + ":*";
    redisCache.deleteKeys(pattern);
    
    // 同时清除基础缓存
    DigitalHuman human = getById(humanId);
    if (human != null) {
        String baseCacheKey = RedisConstants.HUMAN_CODE_CACHE + human.getCode();
        redisCache.deleteObject(baseCacheKey);
    }
}
```

---

## 🔍 语言匹配规则详解

### 3.0 语言降级匹配策略

#### 3.0.1 匹配优先级

**规则**：精确匹配 > 主语言匹配 > 基础信息

**示例一：请求 zh-TW（中文繁体）**
```
1. 精确匹配：zh-TW
   ↓ 匹配到
   使用多语言表中的 zh-TW 数据 ✅

2. 如果 zh-TW 不存在，降级匹配：zh
   ↓ 匹配到
   使用多语言表中的 zh 数据 ✅

3. 如果 zh 也不存在，使用基础信息 ✅
```

**示例二：请求 zh-CN（中文简体）**
```
1. 精确匹配：zh-CN
   ↓ 匹配到
   使用多语言表中的 zh-CN 数据 ✅

2. 如果 zh-CN 不存在，降级匹配：zh
   ↓ 匹配到
   使用多语言表中的 zh 数据 ✅

3. 如果 zh 也不存在，使用基础信息 ✅
```

**示例三：请求 en-US（美式英语）**
```
1. 精确匹配：en-US
   ↓ 匹配到
   使用多语言表中的 en-US 数据 ✅

2. 如果 en-US 不存在，降级匹配：en
   ↓ 匹配到
   使用多语言表中的 en 数据 ✅

3. 如果 en 也不存在，使用基础信息 ✅
```

#### 3.0.2 语言代码格式

**支持格式**：
- **主语言代码**：2位小写字母（ISO 639-1标准）
  - 例如：`zh`、`en`、`es`、`pt`、`fr`、`de`、`ja`、`ko`
- **语言变体**：主语言代码 + 连字符 + 地区代码
  - 例如：`zh-TW`（中文繁体）、`zh-CN`（中文简体）
  - 例如：`en-US`（美式英语）、`en-GB`（英式英语）
  - 例如：`es-ES`（西班牙语-西班牙）、`es-MX`（西班牙语-墨西哥）

**格式规范**：
- 语言代码：2位小写字母
- 地区代码：2位小写字母（可选）
- 格式：`[语言代码]` 或 `[语言代码]-[地区代码]`
- 正则表达式：`^[a-z]{2}(-[a-z]{2})?$`

#### 3.0.3 常见语言变体示例

**中文变体**：
- `zh-TW`：中文繁体（台湾）
- `zh-CN`：中文简体（中国大陆）
- `zh-HK`：中文繁体（香港）
- `zh-SG`：中文简体（新加坡）

**英文变体**：
- `en-US`：美式英语
- `en-GB`：英式英语
- `en-AU`：澳大利亚英语
- `en-CA`：加拿大英语

**西班牙语变体**：
- `es-ES`：西班牙语（西班牙）
- `es-MX`：西班牙语（墨西哥）
- `es-AR`：西班牙语（阿根廷）

**葡萄牙语变体**：
- `pt-PT`：葡萄牙语（葡萄牙）
- `pt-BR`：巴西葡萄牙语

---

## 🔧 管理功能

### 3.1 多语言管理接口（后台管理）

```java
// DigitalHumanManageController.java

/**
 * 获取数字人所有语言版本
 */
@GetMapping("human/{id}/i18n")
public SysResult<?> getHumanI18nList(@PathVariable Long id) {
    List<DigitalHumanI18n> i18nList = digitalHumanI18nDao.selectByHumanId(id);
    return SysResult.success(i18nList);
}

/**
 * 保存或更新多语言数据
 */
@PostMapping("human/{id}/i18n")
public SysResult<?> saveOrUpdateHumanI18n(
        @PathVariable Long id,
        @RequestBody DigitalHumanI18n i18n) {
    i18n.setHumanId(id);
    
    // 检查是否已存在
    DigitalHumanI18n existing = digitalHumanI18nDao.selectByHumanIdAndLanguage(
            id, i18n.getLanguageCode());
    
    if (existing != null) {
        i18n.setId(existing.getId());
        digitalHumanI18nDao.updateByPrimaryKeySelective(i18n);
    } else {
        digitalHumanI18nDao.insertSelective(i18n);
    }
    
    // 清除缓存
    clearHumanI18nCache(id);
    
    return SysResult.success();
}

/**
 * 删除多语言数据
 */
@DeleteMapping("human/{id}/i18n/{languageCode}")
public SysResult<?> deleteHumanI18n(
        @PathVariable Long id,
        @PathVariable String languageCode) {
    DigitalHumanI18n i18n = digitalHumanI18nDao.selectByHumanIdAndLanguage(id, languageCode);
    if (i18n != null) {
        digitalHumanI18nDao.deleteByPrimaryKey(i18n.getId());
        clearHumanI18nCache(id);
    }
    return SysResult.success();
}

**说明**：
- 前端直接使用系统字典接口获取语言列表：`GET /api/system/v1/dict/data/type/system_language`
- 无需在后端额外开发接口，直接复用现有的字典查询功能
- 前端需要将字典数据格式转换为 `LanguageOption` 格式（`code`、`label`、`nativeName`）
```

---

## 📊 API 使用示例

### 4.1 请求示例

#### 方式一：通过请求参数

```http
GET /api/portal/v1/digital/human/code/dh001/info?lang=en
```

#### 方式二：通过 Accept-Language 头

```http
GET /api/portal/v1/digital/human/code/dh001/info
Accept-Language: en-US,en;q=0.9
```

#### 方式三：默认中文

```http
GET /api/portal/v1/digital/human/code/dh001/info
```

### 4.2 响应示例

```json
{
  "code": 200,
  "msg": "success",
  "data": {
    "id": 1,
    "code": "dh001",
    "name": "Digital Assistant",  // 英文名称
    "greetings": "Hello! How can I help you today?",  // 英文问候语
    "summary": "Your intelligent digital assistant",  // 英文描述
    "currentLanguage": "en",  // 当前使用的语言
    // ... 其他字段
  }
}
```

---

## ✅ 实施步骤

### 阶段一：数据库准备
1. ✅ 创建 `digital_human_i18n` 表
2. ✅ 执行数据迁移脚本（将现有中文数据导入）
3. ✅ 创建索引和约束

### 阶段二：后端开发
1. ✅ 创建实体类 `DigitalHumanI18n`
2. ✅ 创建 DAO 层和 MyBatis 映射
3. ✅ 实现语言工具类 `LanguageUtils`
4. ✅ 扩展服务层方法
5. ✅ 修改控制器接口
6. ✅ 实现缓存逻辑

### 阶段三：管理功能
1. ✅ 开发多语言管理接口（后台）
2. ✅ 前端页面开发（多语言编辑）

### 阶段四：测试
1. ✅ 单元测试
2. ✅ 集成测试
3. ✅ 性能测试（缓存效果）
4. ✅ 多语言数据测试

### 阶段五：上线
1. ✅ 数据迁移（非高峰期）
2. ✅ 灰度发布
3. ✅ 监控和优化

---

## 🎯 注意事项

1. **向后兼容**：
   - 如果多语言表没有数据，自动使用基础信息字段值
   - 旧接口仍可使用（默认返回基础信息）

2. **性能优化**：
   - 使用 Redis 缓存多语言数据（包括降级匹配的语言代码）
   - 批量查询优化（列表接口）
   - 降级匹配时，每个语言代码都单独缓存，避免重复查询

3. **数据一致性**：
   - 更新数字人时，清除相关缓存
   - 支持事务保证数据一致性

4. **扩展性**：
   - 后续添加新语言只需在表中插入数据
   - 支持语言变体（如：zh-TW、zh-CN等），无需修改代码
   - 代码无需修改（配置化支持）

5. **语言匹配规则**：
   - 支持语言降级匹配：精确匹配 > 主语言匹配 > 基础信息
   - 例如：请求 `zh-TW` → 优先匹配 `zh-TW` → 匹配不到则匹配 `zh` → 都匹配不到则使用基础信息
   - 语言代码格式：支持主语言代码（如：`zh`）和语言变体（如：`zh-TW`、`zh-CN`）

6. **语言变体管理**：
   - 可以在多语言管理Tab中独立添加语言变体（如：zh-TW、zh-CN）
   - 语言变体和主语言代码是独立的记录，互不影响
   - 例如：可以同时存在 `zh`、`zh-TW`、`zh-CN` 三条记录

---

## 📝 后续优化建议

1. **国际化框架**：考虑使用 Spring 的 `MessageSource` 进行更完善的国际化
2. **自动翻译**：集成翻译 API，自动生成多语言版本
3. **语言检测**：基于用户地理位置自动检测语言
4. **批量导入**：支持 Excel 批量导入多语言数据
5. **翻译审核**：支持翻译内容的审核流程

---

## 🎨 前端设计

### 5.1 目录结构

```
src/views/digital/human/
├── index.vue                    # 数字人列表页
├── detail.vue                   # 数字人详情页
└── components/
    ├── I18nManagement/          # 多语言管理组件（新增）
    │   ├── index.vue
    │   └── I18nForm.vue          # 多语言表单组件
    ├── AffiliateHuman/
    └── KimiFile/
```

### 5.2 API 接口定义

#### 5.2.1 扩展 human.ts API 文件

```typescript
// src/api/digital/human.ts

// ... 现有代码 ...

// 多语言相关接口

/**
 * 获取数字人所有语言版本
 */
export function getHumanI18nList(humanId: number) {
  return request({
    url: `/api/manage/v1/digital/human/${humanId}/i18n`,
    method: 'get'
  })
}

/**
 * 获取系统语言列表（从字典表查询）
 * 直接使用系统字典接口，无需额外接口
 */
export function getSystemLanguages() {
  return request({
    url: '/api/system/v1/dict/data/type/system_language',
    method: 'get'
  }).then((res: any) => {
    if (res.code === 0 && res.data) {
      // 转换为前端需要的格式
      const languageList = res.data.map((dict: any) => ({
        code: dict.dictValue,
        label: dict.dictLabel,
        nativeName: dict.remark || dict.dictLabel
      }))
      return Promise.resolve({
        code: 0,
        data: languageList
      })
    }
    return res
  }).catch(() => {
    // 如果接口失败，返回默认语言列表
    return Promise.resolve({
      code: 0,
      data: [
        { code: 'zh', label: '中文', nativeName: '中文' },
        { code: 'en', label: 'English', nativeName: 'English' },
        { code: 'es', label: 'Español', nativeName: 'Español' },
        { code: 'pt', label: 'Português', nativeName: 'Português' }
      ]
    })
  })
}

/**
 * 保存或更新多语言数据
 */
export function saveOrUpdateHumanI18n(humanId: number, data: DigitalHumanI18n) {
  return request({
    url: `/api/manage/v1/digital/human/${humanId}/i18n`,
    method: 'post',
    data: data
  })
}

/**
 * 删除多语言数据
 */
export function deleteHumanI18n(humanId: number, languageCode: string) {
  return request({
    url: `/api/manage/v1/digital/human/${humanId}/i18n/${languageCode}`,
    method: 'delete'
  })
}
```

#### 5.2.2 TypeScript 类型定义

```typescript
// src/api/digital/type.ts

// ... 现有类型定义 ...

/**
 * 数字人多语言类型
 */
export interface DigitalHumanI18n {
  id?: number
  humanId: number
  languageCode: string  // 'zh' | 'en' | 'es' | 'pt'
  name?: string
  greetings?: string
  summary?: string
  createTime?: string
  updateTime?: string
}

/**
 * 语言选项
 */
export interface LanguageOption {
  code: string
  label: string
  flag?: string  // 可选：国旗图标
}
```

### 5.3 多语言管理组件设计

#### 5.3.1 I18nManagement/index.vue（主组件）

```vue
<template>
  <div class="i18n-management">
    <el-alert
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 20px"
    >
      <template #title>
        <span>提示：多语言配置是增量配置，用于替换基础信息中的对应字段。如果某个语言没有配置，将使用基础信息中的值。</span>
      </template>
    </el-alert>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>多语言管理</span>
          <el-button type="primary" icon="Plus" @click="handleAddLanguage">
            添加语言
          </el-button>
        </div>
      </template>

      <!-- 语言列表 -->
      <el-table
        v-loading="loading"
        :data="displayList"
        border
        style="width: 100%"
      >
        <el-table-column label="语言" width="150" align="center">
          <template #default="scope">
            <div style="display: flex; align-items: center; gap: 8px">
              <el-tag :type="getLanguageTagType(scope.row.languageCode)">
                {{ getLanguageLabel(scope.row.languageCode) }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        
        <el-table-column label="名称" prop="name" min-width="150" show-overflow-tooltip />
        
        <el-table-column label="描述" prop="summary" min-width="150" show-overflow-tooltip />
        
        <el-table-column label="问候语" prop="greetings" min-width="200" show-overflow-tooltip />
        
        <el-table-column label="更新时间" width="160" align="center">
          <template #default="scope">
            <span>{{ scope.row.updateTime ? parseTime(scope.row.updateTime) : '-' }}</span>
          </template>
        </el-table-column>
        
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="scope">
            <el-button
              link
              type="primary"
              icon="Edit"
              @click="handleEdit(scope.row)"
            >
              编辑
            </el-button>
            <el-button
              link
              type="danger"
              icon="Delete"
              @click="handleDelete(scope.row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 多语言编辑对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="600px"
      :close-on-click-modal="false"
      @close="handleDialogClose"
    >
      <I18nForm
        ref="i18nFormRef"
        :human-id="humanId"
        :form-data="currentFormData"
        :language-code="currentLanguageCode"
        @success="handleFormSuccess"
      />
    </el-dialog>
  </div>
</template>

<script lang="ts" setup>
import { ref, reactive, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getHumanI18nList, deleteHumanI18n } from '@/api/digital/human'
import type { DigitalHumanI18n } from '@/api/digital/type'
import type { Human } from '@/api/digital/type'
import I18nForm from './I18nForm.vue'
import { parseTime } from '@/utils/ruoyi'

interface Props {
  humanId: number | string
}

const props = defineProps<Props>()

const emit = defineEmits<{
  switchToBaseInfo: []  // 切换到基础信息Tab
}>()

const loading = ref(false)
const i18nList = ref<DigitalHumanI18n[]>([])
const dialogVisible = ref(false)
const dialogTitle = ref('添加语言')
const currentFormData = ref<DigitalHumanI18n | null>(null)
const currentLanguageCode = ref<string>('')
const i18nFormRef = ref()

// 显示列表：直接使用多语言表中的数据
const displayList = computed(() => {
  return i18nList.value
})

// 系统语言列表（从API获取）
const systemLanguages = ref<Array<{code: string, label: string, nativeName?: string}>>([])

// 加载系统语言列表
const loadSystemLanguages = async () => {
  try {
    const res = await getSystemLanguages()
    if (res.code === 0) {
      systemLanguages.value = res.data || []
    }
  } catch (error) {
    console.error('加载系统语言列表失败:', error)
    // 使用默认语言列表
    systemLanguages.value = [
      { code: 'zh', label: '中文' },
      { code: 'en', label: 'English' },
      { code: 'es', label: 'Español' },
      { code: 'pt', label: 'Português' }
    ]
  }
}

// 获取语言标签
const getLanguageLabel = (code: string) => {
  const option = languageOptions.find(lang => lang.code === code)
  return option?.label || code
}

// 获取语言标签类型
const getLanguageTagType = (code: string) => {
  const option = languageOptions.find(lang => lang.code === code)
  return option?.tagType || ''
}

// 加载多语言列表
const loadI18nList = async () => {
  if (!props.humanId) {
    return
  }
  
  loading.value = true
  try {
    const res = await getHumanI18nList(Number(props.humanId))
    if (res.code === 0) {
      i18nList.value = res.data || []
    }
  } catch (error) {
    console.error('加载多语言列表失败:', error)
  } finally {
    loading.value = false
  }
}

// 添加语言
const handleAddLanguage = () => {
  // 获取已存在的语言代码
  const existingCodes = i18nList.value.map(item => item.languageCode)
  
  // 从系统语言配置中找出未添加的语言
  const availableLanguages = systemLanguages.value.filter(
    lang => !existingCodes.includes(lang.code)
  )
  
  if (availableLanguages.length === 0) {
    // 如果没有可选语言，允许自定义添加
    ElMessageBox.prompt('请输入语言代码（ISO 639-1标准，2位小写字母）', '添加自定义语言', {
      inputPattern: /^[a-z]{2}$/,
      inputErrorMessage: '语言代码必须是2位小写字母',
      inputPlaceholder: '例如：fr, de, ja'
    }).then(({ value }) => {
      if (value && !existingCodes.includes(value)) {
        currentLanguageCode.value = value
        currentFormData.value = null
        dialogTitle.value = `添加${value.toUpperCase()}`
        dialogVisible.value = true
      } else {
        ElMessage.warning('该语言已存在')
      }
    }).catch(() => {})
    return
  }
  
  // 如果有未添加的语言，显示选择对话框
  if (availableLanguages.length === 1) {
    currentLanguageCode.value = availableLanguages[0].code
    currentFormData.value = null
    dialogTitle.value = `添加${availableLanguages[0].label}`
    dialogVisible.value = true
  } else {
    // 多个语言可选时，弹出选择框
    ElMessageBox.select('请选择要添加的语言，或选择"自定义"添加新语言', '添加语言', {
      options: [
        ...availableLanguages.map(lang => ({
          value: lang.code,
          label: `${lang.label} (${lang.code})`
        })),
        { value: '__custom__', label: '自定义语言...' }
      ]
    }).then((code: string) => {
      if (code === '__custom__') {
        // 自定义语言
        ElMessageBox.prompt('请输入语言代码（ISO 639-1标准，2位小写字母）', '添加自定义语言', {
          inputPattern: /^[a-z]{2}$/,
          inputErrorMessage: '语言代码必须是2位小写字母',
          inputPlaceholder: '例如：fr, de, ja'
        }).then(({ value }) => {
          if (value && !existingCodes.includes(value)) {
            currentLanguageCode.value = value
            currentFormData.value = null
            dialogTitle.value = `添加${value.toUpperCase()}`
            dialogVisible.value = true
          } else {
            ElMessage.warning('该语言已存在')
          }
        }).catch(() => {})
      } else {
        currentLanguageCode.value = code
        currentFormData.value = null
        const lang = availableLanguages.find(l => l.code === code)
        dialogTitle.value = `添加${lang?.label || code}`
        dialogVisible.value = true
      }
    }).catch(() => {})
  }
}

// 编辑语言
const handleEdit = (row: DigitalHumanI18n) => {
  currentFormData.value = { ...row }
  currentLanguageCode.value = row.languageCode
  dialogTitle.value = `编辑${getLanguageLabel(row.languageCode)}`
  dialogVisible.value = true
}

// 删除语言
const handleDelete = (row: DigitalHumanI18n) => {
  
  ElMessageBox.confirm(
    `确定要删除${getLanguageLabel(row.languageCode)}版本吗？`,
    '删除确认',
    {
      type: 'warning'
    }
  ).then(async () => {
    try {
      const res = await deleteHumanI18n(Number(props.humanId), row.languageCode)
      if (res.code === 0) {
        ElMessage.success('删除成功')
        loadI18nList()
      }
    } catch (error) {
      console.error('删除失败:', error)
    }
  }).catch(() => {})
}

// 表单提交成功回调
const handleFormSuccess = () => {
  dialogVisible.value = false
  loadI18nList()
}

// 对话框关闭
const handleDialogClose = () => {
  currentFormData.value = null
  currentLanguageCode.value = ''
  i18nFormRef.value?.resetForm()
}

onMounted(() => {
  loadSystemLanguages()
  loadI18nList()
})
</script>

<style scoped lang="scss">
.i18n-management {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }
  
}
</style>
```

#### 5.3.2 I18nForm.vue（表单组件）

```vue
<template>
  <el-form
    ref="formRef"
    :model="form"
    :rules="rules"
    label-width="100px"
  >
    <el-form-item label="语言" prop="languageCode">
      <el-select
        v-model="form.languageCode"
        placeholder="请选择语言"
        :disabled="!!formData"
        style="width: 100%"
      >
        <el-option
          v-for="lang in languageOptions"
          :key="lang.code"
          :label="lang.label"
          :value="lang.code"
        />
      </el-select>
    </el-form-item>
    
    <el-form-item label="名称" prop="name">
      <el-input
        v-model="form.name"
        maxlength="20"
        show-word-limit
        placeholder="请输入数字人名称"
      />
    </el-form-item>
    
    <el-form-item label="描述" prop="summary">
      <el-input
        v-model="form.summary"
        maxlength="50"
        show-word-limit
        placeholder="请输入数字人描述"
      />
    </el-form-item>
    
    <el-form-item label="问候语" prop="greetings">
      <el-input
        v-model="form.greetings"
        type="textarea"
        :autosize="{ minRows: 3, maxRows: 5 }"
        maxlength="200"
        show-word-limit
        placeholder="请输入问候语"
      />
    </el-form-item>
    
    <el-form-item>
      <el-button type="primary" @click="submitForm">保存</el-button>
      <el-button @click="resetForm">重置</el-button>
    </el-form-item>
  </el-form>
</template>

<script lang="ts" setup>
import { ref, reactive, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { saveOrUpdateHumanI18n } from '@/api/digital/human'
import type { DigitalHumanI18n } from '@/api/digital/type'
import type { FormInstance, FormRules } from 'element-plus'

interface Props {
  humanId: number | string
  formData?: DigitalHumanI18n | null
  languageCode?: string
}

const props = defineProps<Props>()
const emit = defineEmits<{
  success: []
}>()

const formRef = ref<FormInstance>()
const form = reactive<DigitalHumanI18n>({
  humanId: Number(props.humanId),
  languageCode: props.languageCode || '',
  name: '',
  greetings: '',
  summary: ''
})

const rules = reactive<FormRules>({
  languageCode: [
    { required: true, message: '请选择语言', trigger: 'change' }
  ],
  name: [
    { required: true, message: '请输入名称', trigger: 'blur' },
    { min: 2, max: 20, message: '长度在 2 到 20 个字符', trigger: 'blur' }
  ],
  summary: [
    { max: 50, message: '长度不能超过 50 个字符', trigger: 'blur' }
  ],
  greetings: [
    { max: 200, message: '长度不能超过 200 个字符', trigger: 'blur' }
  ]
})

const languageOptions = [
  { code: 'zh', label: '中文' },
  { code: 'en', label: 'English' },
  { code: 'es', label: 'Español' },
  { code: 'pt', label: 'Português' }
]

// 监听 formData 变化，初始化表单
watch(
  () => props.formData,
  (newVal) => {
    if (newVal) {
      Object.assign(form, {
        id: newVal.id,
        humanId: Number(props.humanId),
        languageCode: newVal.languageCode,
        name: newVal.name || '',
        greetings: newVal.greetings || '',
        summary: newVal.summary || ''
      })
    } else {
      resetForm()
    }
  },
  { immediate: true, deep: true }
)

// 监听 languageCode 变化
watch(
  () => props.languageCode,
  (newVal) => {
    if (newVal && !props.formData) {
      form.languageCode = newVal
    }
  },
  { immediate: true }
)

// 提交表单
const submitForm = async () => {
  if (!formRef.value) return
  
  await formRef.value.validate(async (valid) => {
    if (valid) {
      try {
        const res = await saveOrUpdateHumanI18n(Number(props.humanId), form)
        if (res.code === 0) {
          ElMessage.success('保存成功')
          emit('success')
        }
      } catch (error) {
        console.error('保存失败:', error)
      }
    }
  })
}

// 重置表单
const resetForm = () => {
  formRef.value?.resetFields()
  Object.assign(form, {
    humanId: Number(props.humanId),
    languageCode: props.languageCode || '',
    name: '',
    greetings: '',
    summary: ''
  })
}

// 暴露方法供父组件调用
defineExpose({
  resetForm
})
</script>
```

### 5.4 基础信息与多语言管理的交互设计

#### 5.4.1 设计原则

**核心概念**：
- **基础信息Tab** = 基础配置（不强调语言属性）
- **多语言管理Tab** = 增量语言配置（支持动态添加任意语言）

**数据关系**：
- 基础信息中的 `name`、`summary`、`greetings` 是基础数据
- 多语言表中的数据是增量配置，用于替换基础信息对应字段
- **数据使用逻辑**：
  1. 请求指定语言代码
  2. 匹配多语言表
  3. 匹配到：使用多语言数据替换基础信息字段
  4. 匹配不到：使用基础信息字段值
- **保存基础信息**：只保存基础信息，不自动同步到多语言表
- **多语言管理Tab**：独立管理多语言配置，与基础信息分离

#### 5.4.2 修改 detail.vue - 保存基础信息

**说明**：基础信息就是基础信息，不需要同步到多语言表。多语言配置在多语言管理Tab中独立管理。

在 `detail.vue` 的 `submitForm` 方法中，只需要保存基础信息：

```typescript
// 在 detail.vue 的 script 部分

/** 提交按钮 */
const submitForm = debounce(
  async () => {
    if ('' !== form.value.logicData && undefined !== form.value.logicData) {
      form.value.logicData = JSON.stringify(JSON.parse(form.value.logicData))
    }
    proxy.$refs['humanRef'].validate(async (valid) => {
      if (valid) {
        infoLoading.value = true
        try {
          if (form.value.id != undefined) {
            // 更新数字人基础信息
            const response = await updateHuman(form.value)
            if (response.code === 0) {
              proxy.$modal.msgSuccess('修改成功')
              goList()
            }
          } else {
            // 新增数字人
            const response = await addHuman(form.value)
            if (response.code === 0) {
              proxy.$modal.msgSuccess('新增成功')
              goList()
            }
          }
        } catch (error) {
          console.error('保存失败:', error)
        } finally {
          infoLoading.value = false
        }
      }
    })
  },
  500,
  { leading: false }
)
```

#### 5.4.3 修改 detail.vue - 添加多语言管理Tab

在 `detail.vue` 中添加多语言管理 Tab：

```vue
<!-- 在 el-tabs 中添加新的 tab-pane，放在基础信息之后 -->
<el-tab-pane label="多语言管理" name="i18n" class="second-tab" v-if="id">
  <el-row>
    <el-col :span="24">
      <I18nManagement 
        :human-id="id" 
        v-if="currTabs === 'i18n'"
      />
    </el-col>
  </el-row>
</el-tab-pane>
```

在 script 中导入组件并添加事件处理：

```typescript
import I18nManagement from './components/I18nManagement/index.vue'

```

### 5.5 交互流程设计

#### 5.5.1 数据流向图

```
基础信息Tab
    ↓ 保存
数字人基础表 (digital_human)
    ↓ 读取（降级匹配）
API请求（如：zh-TW）
    ↓
多语言表 (digital_human_i18n)
    ├─ 优先匹配：zh-TW（精确匹配）
    ├─ 降级匹配：zh（主语言匹配）
    └─ 都匹配不到：使用基础信息

多语言管理Tab
    ↓ 编辑
多语言表 (digital_human_i18n) - 支持语言变体（如：zh-TW、zh-CN、en-US等）
```

#### 5.5.2 用户操作流程

**场景一：编辑中文版本（基础配置）**
1. 用户在"基础信息"Tab中编辑：角色名称、角色描述、问候语
2. 点击"保存"按钮
3. 系统同时更新：
   - 数字人基础表（digital_human）
   - 多语言表中的中文版本（digital_human_i18n，language_code='zh'）
4. 保存成功后，跳转到列表页

**场景二：查看多语言版本**
1. 用户切换到"多语言管理"Tab
2. 系统显示：
   - 中文版本（从基础信息获取，标注"基础配置"）
   - 其他已添加的语言版本（从多语言表获取）
3. 中文版本的操作按钮显示"在基础信息中编辑"

**场景三：添加语言版本（支持语言变体）**
1. 用户在"多语言管理"Tab点击"添加语言"
2. 系统自动识别未添加的语言（包括语言变体，如：zh-TW、zh-CN、en-US等）
3. 如果只有一个可选语言，直接打开编辑对话框
4. 如果有多个可选语言，弹出选择框
5. 用户可以选择：
   - 从系统语言配置中选择（如：zh-TW、zh-CN、en-US等）
   - 自定义添加新语言（ISO 639-1标准，如：zh-TW、en-GB等）
6. 用户填写对应语言的内容并保存
7. 数据保存到多语言表，列表自动刷新

**场景四：API请求语言匹配（降级匹配）**
1. 用户请求数字人详情，指定语言代码（如：zh-TW）
2. 系统按优先级匹配：
   - **第一优先级**：精确匹配 `zh-TW`
   - **第二优先级**：如果 `zh-TW` 不存在，降级匹配 `zh`
   - **第三优先级**：如果 `zh` 也不存在，使用基础信息
3. 返回匹配到的数据

**场景五：编辑语言版本**
1. 用户在"多语言管理"Tab点击某个语言版本的"编辑"按钮
2. 弹出编辑对话框，显示当前语言的内容（支持语言变体）
3. 用户修改后保存
4. 数据更新到多语言表，列表自动刷新

**场景六：删除语言版本**
1. 用户在"多语言管理"Tab点击某个语言版本的"删除"按钮
2. 系统弹出确认对话框
3. 确认后删除多语言表中的对应记录
4. 列表自动刷新

#### 5.5.3 数据同步机制

**保存基础信息时的同步逻辑**：
```typescript
// 伪代码
async function saveBaseInfo(formData) {
  // 1. 保存到数字人基础表
  await updateHuman(formData)
  
  // 2. 同步到多语言表的中文版本
  await saveOrUpdateHumanI18n(humanId, {
    languageCode: 'zh',
    name: formData.name,
    summary: formData.summary,
    greetings: formData.greetings
  })
}
```

**多语言管理Tab的数据获取**：
```typescript
// 伪代码
function getDisplayList() {
  // 1. 中文版本：从基础信息（props.baseInfo）获取
  const chineseVersion = {
    languageCode: 'zh',
    name: baseInfo.name,
    summary: baseInfo.summary,
    greetings: baseInfo.greetings
  }
  
  // 2. 其他语言版本：从API获取（已过滤中文）
  const otherVersions = i18nList.filter(item => item.languageCode !== 'zh')
  
  // 3. 合并显示
  return [chineseVersion, ...otherVersions]
}
```

### 5.6 UI/UX 设计要点

#### 5.6.1 界面布局
- **卡片式布局**：使用 `el-card` 包装，清晰展示功能区域
- **提示信息**：顶部显示提示，说明中文版本在基础信息中编辑
- **表格展示**：使用 `el-table` 展示所有语言版本
- **标签区分**：
  - 不同语言使用不同颜色的 `el-tag` 区分
  - 中文版本额外标注"基础配置"标签（绿色）
- **视觉区分**：中文版本的文字使用灰色斜体，表示这是基础配置

#### 5.6.2 交互设计

**基础信息Tab**：
- **字段标识**：角色名称、角色描述、问候语这三个字段明确标注为中文版本
- **保存提示**：保存时提示"将同步更新中文版本"
- **数据同步**：保存成功后，多语言管理Tab中的中文版本自动更新

**多语言管理Tab**：
- **中文版本特殊处理**：
  - 显示"基础配置"标签
  - 操作按钮显示"在基础信息中编辑"
  - 点击后自动切换到基础信息Tab
  - 文字样式为灰色斜体
- **其他语言版本**：
  - 正常显示编辑和删除按钮
  - 可以独立编辑和删除
- **添加语言**：点击"添加语言"按钮，自动识别未添加的语言
- **表单验证**：实时验证，提示用户输入规范
- **成功反馈**：操作成功后显示提示消息并刷新列表

#### 5.6.3 用户体验优化
- **数据一致性**：确保基础信息中的中文版本与多语言管理Tab中显示的一致
- **操作引导**：清晰的提示和引导，让用户知道在哪里编辑中文版本
- **加载状态**：数据加载时显示 loading 动画
- **空状态处理**：无其他语言版本时显示友好提示
- **错误处理**：API 调用失败时显示错误提示，但不影响基础信息的保存
- **响应式设计**：适配不同屏幕尺寸
- **Tab切换**：从多语言管理Tab点击"在基础信息中编辑"时，平滑切换到基础信息Tab

### 5.6 功能特性

#### 5.6.1 核心功能
1. **查看所有语言版本**：列表展示数字人的所有语言版本
2. **添加新语言**：支持添加英文、西班牙语、葡萄牙语
3. **编辑语言内容**：修改名称、描述、问候语
4. **删除语言版本**：删除不需要的语言版本（中文除外）
5. **实时更新**：操作后立即刷新列表

#### 5.6.2 数据校验
- **必填字段**：语言代码、名称为必填
- **长度限制**：
  - 名称：2-20 个字符
  - 描述：最多 50 个字符
  - 问候语：最多 200 个字符
- **语言唯一性**：每个数字人每种语言只能有一条记录

### 5.7 交互设计总结

#### 5.7.1 核心设计理念

**"基础信息 = 基础配置"**：
- 基础信息Tab中的三个字段（角色名称、角色描述、问候语）是基础数据
- 不强调语言属性，就是最基础的配置
- 用户无需切换Tab即可编辑基础信息

**"多语言管理 = 增量配置"**：
- 多语言管理Tab是纯增量配置，独立管理多语言数据
- 支持动态添加任意语言，不限定固定语言种类
- 可以从系统语言配置中选择，也可以自定义添加新语言
- 与基础信息完全分离，互不干扰

**数据使用逻辑**：
1. 请求指定语言代码
2. 通过语言代码匹配多语言表
3. **匹配到**：使用多语言表中的数据替换基础信息对应字段
4. **匹配不到**：使用基础信息中的字段值

#### 5.7.2 关键交互点

1. **数据使用机制**：
   - 请求指定语言代码 → 匹配多语言表 → 匹配到则替换，匹配不到则用基础信息
   - 基础信息和多语言表完全分离，互不干扰
   - 保存基础信息时，只保存基础信息，不涉及多语言表

2. **用户引导**：
   - 多语言管理Tab顶部显示提示："多语言配置是增量配置，用于替换基础信息中的对应字段。如果某个语言没有配置，将使用基础信息中的值。"
   - 基础信息Tab：独立编辑基础信息，不涉及多语言

3. **数据独立性**：
   - 基础信息和多语言表完全独立
   - 多语言表是纯增量配置，不影响基础信息
   - 删除多语言配置不影响基础信息

4. **操作便捷性**：
   - 基础信息编辑：直接在基础信息Tab操作
   - 多语言配置：在多语言管理Tab中独立管理
   - 添加语言：可以从系统语言配置中选择，也可以自定义添加（ISO 639-1标准）

5. **语言扩展性**：
   - 支持动态添加任意语言，不限定固定语言种类
   - 系统语言配置表管理可用语言列表
   - 自定义语言需要符合ISO 639-1标准（2位小写字母）

#### 5.7.3 设计优势

✅ **逻辑简单**：不涉及默认语言概念，逻辑清晰易懂  
✅ **完全解耦**：基础信息和多语言表完全独立，互不干扰  
✅ **扩展性强**：支持动态添加任意语言，不限定固定语言种类  
✅ **操作清晰**：基础信息就是基础信息，多语言就是增量配置  
✅ **国际化友好**：符合ISO 639-1标准，支持全球各种语言  
✅ **向后兼容**：不影响现有基础信息的编辑流程，多语言表是纯增量

### 5.8 实施步骤

#### 阶段一：基础准备
1. ✅ 创建组件目录结构 `components/I18nManagement/`
2. ✅ 定义 TypeScript 类型 `DigitalHumanI18n`
3. ✅ 扩展 API 接口文件 `human.ts`
4. ✅ 添加多语言管理相关API接口

#### 阶段二：组件开发
1. ✅ 开发 `I18nManagement/index.vue` 主组件
   - 实现语言列表展示（从API获取所有多语言数据）
   - 实现语言版本的增删改
2. ✅ 开发 `I18nForm.vue` 表单组件
   - 实现表单验证
   - 支持新增和编辑模式
3. ✅ 实现数据加载和展示逻辑
   - 所有语言版本从 API 获取
   - 与基础信息完全分离

#### 阶段三：集成到详情页
1. ✅ 修改 `detail.vue`：
   - 添加多语言管理Tab
   - `submitForm` 方法只保存基础信息，不涉及多语言表
2. ✅ 多语言管理组件独立运行
   - 不需要传递基础信息
   - 完全独立管理多语言配置

#### 阶段四：测试验证
1. ✅ 测试基础信息保存（不影响多语言表）
2. ✅ 测试多语言管理Tab显示所有语言版本
3. ✅ 测试添加语言版本
4. ✅ 测试编辑语言版本
5. ✅ 测试删除语言版本
6. ✅ 测试API请求：匹配到多语言数据时替换基础信息字段
7. ✅ 测试API请求：匹配不到多语言数据时使用基础信息字段

#### 阶段五：优化完善
1. ✅ 添加加载状态和错误处理
2. ✅ 优化 UI 样式和提示信息
3. ✅ 添加操作确认和成功提示
4. ✅ 优化用户体验细节

---

---

## 📝 方案优化说明

### 使用系统字典表替代独立语言配置表

**优化原因**：
- ✅ **减少数据库表数量**：复用现有的 `sys_dict_data` 表，无需创建新表
- ✅ **统一配置管理**：语言配置与其他字典配置统一管理，便于维护
- ✅ **利用现有功能**：可以使用现有的字典管理界面动态配置语言

**字典表字段映射**：
- `dict_type` = `'system_language'`：固定值，标识这是语言配置
- `dict_value`：存储语言代码（如：`zh`、`en`、`zh-TW`、`zh-CN`等）
- `dict_label`：存储语言显示名称（如：`中文`、`English`等）
- `remark`：存储本地语言名称（如：`中文`、`English`、`Español`等）
- `dict_sort`：排序字段
- `status`：状态（1-启用，0-禁用）

**使用方式**：
1. 在字典管理界面创建字典类型：`system_language`
2. 在字典数据中添加语言配置项
3. 前端直接使用系统字典接口获取：`GET /api/system/v1/dict/data/type/system_language`
4. 前端将字典数据格式转换为 `LanguageOption` 格式（`code`、`label`、`nativeName`）

**优势**：
- 无需额外开发字典管理功能
- 无需在后端额外开发接口，直接复用现有的字典查询功能
- 支持通过界面动态添加和配置语言
- 与系统其他字典配置保持一致的管理方式

---

*方案版本: v1.2*  
*创建日期: 2025-01-08*  
*更新日期: 2025-01-08*  
*优化说明: 使用系统字典表替代独立语言配置表*

