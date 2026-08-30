package com.nxin.chatbot.common.utils.business;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.enums.DatasetFetchModeEnum;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * function 技能名称与 {@code function_detail.english_name} 格式校验。
 */
public final class FunctionEnglishNameUtils {

    private static final Pattern CHINESE_PATTERN = Pattern.compile("[\\u4e00-\\u9fa5]");

    /** 技能中文名称：禁止 @、# */
    private static final Pattern SKILL_NAME_FORBIDDEN_PATTERN = Pattern.compile("[@#]");

    /** 英文名称：英文字母与数字，段间可用中划线或下划线；亦允许 camelCase 连续拼写 */
    private static final Pattern ENGLISH_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9]+([_-][a-zA-Z0-9]+)*$");

    /** DataHub 取数方式时默认追加在 {@code english_name} 末尾的后缀 */
    public static final String DATAHUB_ENGLISH_NAME_SUFFIX = "-datahub";

    private FunctionEnglishNameUtils() {
    }

    /**
     * 校验技能名称非空、不含 @、#。
     *
     * @return empty=通过，否则为对用户可见的错误文案
     */
    public static Optional<String> validateSkillName(String name) {
        if (StringUtils.isBlank(name)) {
            return Optional.of("技能名称不能为空");
        }
        String trimmed = name.trim();
        if (SKILL_NAME_FORBIDDEN_PATTERN.matcher(trimmed).find()) {
            return Optional.of("技能名称不能含有 @ 或 #");
        }
        return Optional.empty();
    }

    /**
     * 校验 englishName 非空、长度、不含中文、不含特殊符号（允许英文字母与数字）。
     *
     * @return empty=通过，否则为对用户可见的错误文案
     */
    public static Optional<String> validate(String englishName) {
        if (StringUtils.isBlank(englishName)) {
            return Optional.of("英文名称不能为空");
        }
        String trimmed = englishName.trim();
        if (trimmed.length() > ConstantsSystem.FUNCTION_ENGLISH_NAME_MAX_LEN) {
            return Optional.of("英文名称长度不能超过" + ConstantsSystem.FUNCTION_ENGLISH_NAME_MAX_LEN);
        }
        if (CHINESE_PATTERN.matcher(trimmed).find()) {
            return Optional.of("英文名称不能含有中文");
        }
        if (!ENGLISH_NAME_PATTERN.matcher(trimmed).matches()) {
            return Optional.of("英文名称不能含有特殊符号");
        }
        return Optional.empty();
    }

    /**
     * DataHub 取数方式时在 {@code english_name} 末尾追加 {@link #DATAHUB_ENGLISH_NAME_SUFFIX}；已含后缀则原样返回。
     */
    public static String applyDatahubEnglishNameSuffix(String englishName) {
        if (StringUtils.isBlank(englishName)) {
            return englishName;
        }
        String trimmed = englishName.trim();
        if (hasDatahubEnglishNameSuffix(trimmed)) {
            return trimmed;
        }
        return trimmed + DATAHUB_ENGLISH_NAME_SUFFIX;
    }

    /**
     * 按取数方式处理英文名：DataHub 时追加 {@link #DATAHUB_ENGLISH_NAME_SUFFIX}。
     */
    public static String applyEnglishNameSuffixForFetchMode(String englishName, Integer datasetFetchMode) {
        if (DatasetFetchModeEnum.resolve(datasetFetchMode) != DatasetFetchModeEnum.DATAHUB) {
            return englishName;
        }
        return applyDatahubEnglishNameSuffix(englishName);
    }

    public static boolean hasDatahubEnglishNameSuffix(String englishName) {
        if (StringUtils.isBlank(englishName)) {
            return false;
        }
        return englishName.trim().toLowerCase(Locale.ROOT).endsWith(DATAHUB_ENGLISH_NAME_SUFFIX);
    }
}
