package com.nxin.chatbot.common.constants;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;

/**
 * 短信消息常量
 *
 * @author wenyongyuan
 * @date 2024/01/29 17:43:16
 **/
@Configuration
public class AlarmMessageConstant {

    public static final HashMap<String, JSONArray > DEFAULT_MESSAGE_USER_INFO = new HashMap<>();
    static {
        /*测试开始*/
        JSONArray item1 = new JSONArray();
        JSONObject userInfo = new JSONObject();
        userInfo.put("userName","李梦炜");
        userInfo.put("phone","18601156335");
        userInfo.put("userId","31315");
        JSONObject warningUserInfo = new JSONObject();
        warningUserInfo.put("userName","王晟");
        warningUserInfo.put("phone","18611921226");
        warningUserInfo.put("userId","1787410");
        item1.add(userInfo);
        item1.add(warningUserInfo);
        DEFAULT_MESSAGE_USER_INFO.put("31315", item1);

        JSONArray item2 = new JSONArray();
        JSONObject pro2 = new JSONObject();
        pro2.put("userName","王晟");
        pro2.put("phone","18611921226");
        pro2.put("userId","1787410");
        JSONObject warning1 = new JSONObject();
        warning1.put("userName","文永远");
        warning1.put("phone","13272682865");
        warning1.put("userId","1815976");
        item2.add(pro2);
        item2.add(warning1);
        DEFAULT_MESSAGE_USER_INFO.put("1787410", item2);

        JSONArray item3 = new JSONArray();
        JSONObject pro3 = new JSONObject();
        pro3.put("userName","王晟");
        pro3.put("phone","18611921226");
        pro3.put("userId","1787410");
        JSONObject warning3 = new JSONObject();
        warning3.put("userName","文永远");
        warning3.put("phone","13272682865");
        warning3.put("userId","1815976");
        item3.add(pro3);
        item3.add(warning3);
        DEFAULT_MESSAGE_USER_INFO.put("1787161", item3);
        /*测试结束*/
         /*生产开始*/
        JSONArray item4 = new JSONArray();
        JSONObject pro4 = new JSONObject();
        pro4.put("userName","王晟");
        pro4.put("phone","18611921226");
        pro4.put("userId","3232431");
        JSONObject warning4 = new JSONObject();
        warning4.put("userName","文永远");
        warning4.put("phone","13272682865");
        warning4.put("userId","1815976");
        item4.add(pro4);
        item4.add(warning4);
        DEFAULT_MESSAGE_USER_INFO.put("3232431", item4);
        DEFAULT_MESSAGE_USER_INFO.put("2289087", item4);

        JSONArray item5 = new JSONArray();
        JSONObject pro5 = new JSONObject();
        pro5.put("userName","李梦炜");
        pro5.put("phone","18601156335");
        pro5.put("userId","2389103");
        JSONObject warning5 = new JSONObject();
        warning5.put("userName","文永远");
        warning5.put("phone","13272682865");
        warning5.put("userId","1815976");
        item5.add(pro5);
        item5.add(warning5);
        DEFAULT_MESSAGE_USER_INFO.put("2389103", item5);

        JSONArray item6 = new JSONArray();
        JSONObject pro6 = new JSONObject();
        pro6.put("userName","潘哲信");
        pro6.put("phone","13521317202");
        pro6.put("userId","2379311");
        JSONObject warning6 = new JSONObject();
        warning6.put("userName","文永远");
        warning6.put("phone","13272682865");
        warning6.put("userId","1815976");
        item6.add(pro6);
        item6.add(warning6);
        DEFAULT_MESSAGE_USER_INFO.put("2379311", item6);
        JSONArray item7 = new JSONArray();
        JSONObject pro7 = new JSONObject();
        pro7.put("userName","金相龙");
        pro7.put("phone","13261146876");
        pro7.put("userId","2834897");
        JSONObject warning7 = new JSONObject();
        warning7.put("userName","文永远");
        warning7.put("phone","13272682865");
        warning7.put("userId","1815976");
        item7.add(pro7);
        item7.add(warning7);
        DEFAULT_MESSAGE_USER_INFO.put("1815976", item7);
        /*生产结束*/
    }

}
