package com.nxin.chatbot.action.vo;


/**
 * @Description: 用户请求
 * @Author: wenyongyuan
 * @Date: 2025/8/19
 **/
public record UserQueryParamRecord(
        String id,String cellPhone, String loginName, String personName
) {
}
