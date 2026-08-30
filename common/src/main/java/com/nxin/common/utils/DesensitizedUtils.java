package com.nxin.common.utils;


import org.apache.commons.lang3.StringUtils;

/**
 * 脱敏工具类
 *
 * @author slj
 * @date 2022/09/06 19:21
 **/
public class DesensitizedUtils {

    public static final String reg = "^.*\\d{11}.*$";

    /**
     * 一、姓名
     *
     * 1, 脱敏规则: 只显示第一个汉字,比如李某某置换为李**, 李某置换为李*
     *
     * @param fullName 全名
     * @return 脱敏结果
     */
    public static String desensitizedName(String fullName) {
        if (StringUtils.isNotEmpty(fullName)) {
            String name = StringUtils.left(fullName, 1);
            return StringUtils.rightPad(name, StringUtils.length(fullName), "*");
        }
        return fullName;
    }

    /**
     * 二、手机号
     *
     * 1, 脱敏规则: 保留前三后四, 比如15638296218置换为156****6218
     *
     * @param phoneNumber 手机号
     * @return 脱敏结果
     */
    public static String desensitizedPhoneNumber(String phoneNumber) {
        if (StringUtils.isNotEmpty(phoneNumber)) {
            phoneNumber = phoneNumber.replaceAll("(\\w{3})\\w*(\\w{4})", "$1****$2");
        }
        return phoneNumber;
    }

    /**
     * 三、身份证号
     *
     * 1, 脱敏规则: 保留前六后三, 适用于15位和18位身份证号
     *
     * 方式一: 需要判断身份证号位数
     *
     * @param idNumber 身份证号
     * @return 脱敏结果
     */
    public static String desensitizedIdNumber(String idNumber) {
        if (StringUtils.isNotEmpty(idNumber)) {
            if (idNumber.length() == 15) {
                idNumber = idNumber.replaceAll("(\\w{6})\\w*(\\w{3})", "$1******$2");
            }
            if (idNumber.length() == 18) {
                idNumber = idNumber.replaceAll("(\\w{6})\\w*(\\w{3})", "$1*********$2");
            }
        }
        return idNumber;
    }

    /**
     * 四、地址
     *
     * 1, 脱敏规则: 从第4位开始隐藏,隐藏8位
     *
     * 因地址位数是不确定的,所以结尾长度为总长度减去 前面保留长度和隐藏长度之和 address.length()-11
     *
     * @param address 地址
     * @return
     */
    public static String desensitizedAddress(String address) {
        if (StringUtils.isNotEmpty(address)) {
            return StringUtils.left(address, 3).concat(StringUtils.removeStart(StringUtils.leftPad(StringUtils.right(address, address.length() - 11), StringUtils.length(address), "*"), "***"));
        }
        return address;
    }

    /**
     * 五、登录名脱敏 含有11位数字登录名 按手机号脱敏
     * 1、 String reg = "^.*\\d{11}.*$";
     */
    public static String desensitizedLoginName(String loginName) {
        if (StringUtils.isNotEmpty(loginName) && loginName.matches(reg)) {
            return desensitizedPhoneNumber(loginName);
        }
        return loginName;
    }

    /**
     *  六、判断登录名内是否有11位数字
     * @param loginName 登录名
     * @return 是/否
     */
    public static Boolean checkLoginName(String loginName) {
        return StringUtils.isNotEmpty(loginName) && loginName.matches(reg);
    }

    /**
     * 七、脱敏字符串 自定义 前font位 后end位 星位数
     *
     * 1, 脱敏规则: 只显示第一个汉字,比如李某某置换为李**, 李某置换为李*
     *
     * @param str  字符串
     * @return 脱敏结果
     */
    public static String desensitizedStr(String str, int frontLen, int endLen) {
        if (StringUtils.isBlank(str) || str.length() <= frontLen+endLen) {
            return str;
        }
        String firstFourChars = str.substring(0, frontLen);
        String lastFourChars = str.substring(str.length() - endLen);
        String sensitiveInfo = str.substring(frontLen, str.length() - endLen);
        String mask = "*";
        String maskedInfo = sensitiveInfo.replaceAll(".", mask);
        return firstFourChars + maskedInfo + lastFourChars;
    }


}
