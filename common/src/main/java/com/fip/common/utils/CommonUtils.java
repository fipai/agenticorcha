package com.nxin.common.utils;

import com.nxin.common.entity.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.scheduling.support.CronExpression;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.nxin.common.constants.Constants.*;

/**
 * @Classname CommonUtils
 * @Description 公共工具类
 * @Date 2022-08-01 10:58:26
 * @Created by WenYongYuan
 */
@Slf4j
public class CommonUtils {

    /**
     * 中文
     */
    private static final Pattern CONTAIN_CHINESE = Pattern.compile("[\u4e00-\u9fa5]");

    /**
     * 是否含有中文
     */
    public static boolean isContainChinese(String str) {
        if (StringUtils.isBlank(str)) {
            return false;
        }
        Matcher m = CONTAIN_CHINESE.matcher(str);
        if (m.find()) {
            return true;
        }
        return false;
    }

    public static String checkSfLogisticsNum(String logisticsCom) {
        if (logisticsCom.length() < 2) {
            return logisticsCom;
        }
        logisticsCom = logisticsCom.toUpperCase();
        String str = logisticsCom.substring(0, 2);
        if (str.matches("[0-9]+")) {
            return EXPRESS_SF_CODE + logisticsCom;
        }
        if (EXPRESS_SF_CODE.equals(str)) {
            return logisticsCom;
        }
        return getString(logisticsCom, str, EXPRESS_F_CODE, EXPRESS_S_CODE, EXPRESS_SF_CODE);
    }

    public static String checkJdLogisticsNum(String logisticsCom) {
        if (logisticsCom.length() < 2) {
            return logisticsCom;
        }
        logisticsCom = logisticsCom.toUpperCase();
        String str = logisticsCom.substring(0, 2);
        if (str.matches("[0-9]+")) {
            return EXPRESS_JD_CODE + logisticsCom;
        }
        if (EXPRESS_JD_CODE.equals(str)) {
            return logisticsCom;
        }
        return getString(logisticsCom, str, EXPRESS_D_CODE, EXPRESS_J_CODE, EXPRESS_JD_CODE);
    }

    public static String checkYtLogisticsNum(String logisticsCom) {
        if (logisticsCom.length() < 2) {
            return logisticsCom;
        }
        logisticsCom = logisticsCom.toUpperCase();
        String str = logisticsCom.substring(0, 2);
        if (str.matches("[0-9]+")) {
            return EXPRESS_YT_CODE + logisticsCom;
        }
        if (EXPRESS_YT_CODE.equals(str)) {
            return logisticsCom;
        }
        return getString(logisticsCom, str, EXPRESS_T_CODE, EXPRESS_Y_CODE, EXPRESS_YT_CODE);
    }

    private static String getString(String logisticsCom, String str, String expressCode1,
                                    String expressCode2, String expressCode) {
        boolean b = Character.isLowerCase(str.charAt(0)) || Character.isUpperCase(str.charAt(0));
        if (str.contains(expressCode1) && b) {
            return expressCode2 + logisticsCom;
        }
        if (str.contains(expressCode2) && b) {
            String replace = str.replace(expressCode2, expressCode);
            String substring = logisticsCom.substring(2);
            return replace + substring;
        }
        b = Character.isLowerCase(str.charAt(1)) || Character.isUpperCase(str.charAt(1));
        if (b) {
            String replace = str.replace(expressCode2, "").replace(expressCode1, "");
            String substring = logisticsCom.substring(2);
            return expressCode + replace + substring;
        }
        return logisticsCom;
    }

    /**
     * 获取字符串长度
     *
     * @param input
     * @return
     */
    public static int getLengthInUtf8Bytes(String input) {
        if (StringUtils.isBlank(input)) {
            return 0;
        }
        byte[] bytes;
        bytes = input.getBytes(StandardCharsets.UTF_8);
        return bytes.length;
    }

    /**
     * 获取double小数位
     * @param number
     * @return
     */
    public static int getDecimalPlaces(Double number) {
        if (null == number) {
            return 0;
        }
        String numberString = String.valueOf(number);
        String decimalPart = numberString.split("\\.")[1];
        return decimalPart.length();
    }

    /**
     *
     * @param longStr 长字符串
     * @param mixStr 子字符串
     * @return 包含个数
     */
    public static int countStr(String longStr, String mixStr) {
        //如果确定传入的字符串不为空，可以把下面这个判断去掉，提高执行效率
        if (StringUtils.isBlank(longStr)){
            return 0;
        }
        int count = 0;
        int index = 0;
        while((index = longStr.indexOf(mixStr,index))!= -1){
            index = index + mixStr.length();
            count++;
        }
        return count;
    }

    /**
     * 获取本机ip
     * @return
     */
    public static String getLocalIp() {
        try {
            InetAddress localHost = InetAddress.getLocalHost();
            return localHost.getHostAddress();
        } catch (UnknownHostException e) {
            log.error("获取本机ip异常:[{}]", e.getMessage());
            return "";
        }
    }
    /**
     * 对 List 做内存分页（左闭右开区间 [{@code fromIndex}, {@code fromIndex + pageSize}) 与源 List 求交）。
     *
     * @param list      全量列表，不可为 null 时方可分页；允许 empty
     * @param fromIndex 起始下标（0-based），与 {@link PageInfo#getPageNum()} 语义一致（实为 SQL offset）
     * @param pageSize  每页条数，须为正数
     * @return 当前页副本；参数非法或起始下标越界时返回空 List
     */
    public static <T> List<T> paginate(List<T> list, int fromIndex, int pageSize) {
        if (list == null || list.isEmpty() || fromIndex < 0 || pageSize <= 0) {
            return new ArrayList<>();
        }
        if (fromIndex >= list.size()) {
            return new ArrayList<>();
        }
        int toIndex = Math.min(fromIndex + pageSize, list.size());
        return new ArrayList<>(list.subList(fromIndex, toIndex));
    }

    /**
     * 使用 {@link PageInfo} 的 offset / pageSize 对 List 分页，与全库分页后再内存过滤的场景配套。
     * <p>offset 取自 {@link PageInfo#getPageNum()}（实现为 {@code (pageNum - 1) * pageSize}）。</p>
     *
     * @param list     已过滤后的全量列表
     * @param pageInfo 分页参数，为 null 时按 offset=0、pageSize=10
     */
    public static <T> List<T> paginate(List<T> list, PageInfo pageInfo) {
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }
        int fromIndex = 0;
        int pageSize = 10;
        if (pageInfo != null) {
            Integer off = pageInfo.getPageNum();
            if (off != null && off >= 0) {
                fromIndex = off;
            }
            Integer ps = pageInfo.getPageSize();
            if (ps != null && ps > 0) {
                pageSize = ps;
            }
        }
        return paginate(list, fromIndex, pageSize);
    }

    /**
     * 校验是否是正确的cron表达式
     * @param cronExpression
     * @return
     */
    public static boolean isValidCronExpression(String cronExpression) {
        return CronExpression.isValidExpression(cronExpression);
    }


}
