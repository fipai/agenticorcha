package com.nxin.chatbot.llm.dto.message;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.HashSet;

/**
 * @Description: 预警消息
 * @Author: wenyongyuan
 * @Date: 2023/12/26
 **/
@Data
public class AlarmMsgResultDto implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;
    /**
     * smsWarningMessageInfoMap,smsProductMessageInfoMap, zntWarningMessageInfoMap , zntProductMessageInfoMap
     */

    /**
     * sms 生产预警 phone:message(短信)
     */
    private HashMap<String, String> smsWarningMessageInfoMap = new HashMap<>();

    /**
     * sms 生产提示
     */
    private HashMap<String, String> smsProductMessageInfoMap = new HashMap<>();
    /**
     * znt  生产预警 userId:message(znt消息)
     */
    private HashMap<String, String> zntWarningMessageInfoMap = new HashMap<>();
    /**
     * znt  生产提示
     */
    private HashMap<String, String> zntProductMessageInfoMap = new HashMap<>();

    /**
     * 预警内容：Set<人员名称>
     */
    private HashMap<String, HashSet<String>> productMessageUserNameMap = new HashMap<>();
    private HashMap<String, HashSet<String>> warningMessageUserNameMap = new HashMap<>();

    /**
     * 消息前缀
     */
    private String messagePrefix;


    /**
     *发送结果描述
     */
    private String sendResultDesc;


    /**
     * 用户信息
     */
    private HashMap<Long, JSONObject> userInfoMap;


}
