package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.llm.domain.UserChats;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 智农通服务----聊天内网
 * zntchat.nxin.com
 *
 * @author slj
 * @date 2023/08/24 10:30
 **/
@Component
@ConfigurationProperties(prefix = "zntchat")
@Data
public class ZntChatProperties {

    private Logger logger = LoggerFactory.getLogger(ZntChatProperties.class);
    private String host;
    /**
     zntchat.findPublicHistoryMessages = /findPublicHistoryMessages
     */
    private String findPublicHistoryMessages;
    // /digitalPeople/clearUnReadNum
    private String clearUnReadNumForAsyncReply;


    /**
     * 1、聊天记录接口
     *
     * @return 数据
     */
    public JSONArray findPublicHistoryMessages(String boId, String accountId,String messageRound) {
        long start = System.currentTimeMillis();
        //https://zntchat.t.nxin.com/findPublicHistoryMessages?userId=1876766&accountId=125
        String url = String.format("%s%s?userId=%s&accountId=%s&messageRound=%s", host, findPublicHistoryMessages, boId, accountId, messageRound);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        logger.info("【智农通聊天-zntchat】聊天记录接口：耗时：【{}ms】,参数：{}", end - start, messageRound);

        JSONArray result = new JSONArray();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA);
            }
            else {
                logger.info("【结果异常】【智农通聊天-zntchat】聊天记录接口 ：【{}】,{}", url, response);
            }
        }
        return result;
    }

    /**
     * 2、组合历史聊天-上文
     * @param webhookVo 参数
     * @param type 1-通道1 2-通道2
     * @return 聊天参数
     */
    public List<UserChats> getChatHistory(WebhookVo webhookVo, Integer type){

        JSONArray array = findPublicHistoryMessages(webhookVo.getBoId()
                ,String.valueOf(webhookVo.getCode()),webhookVo.getMessageRound());
        List<UserChats> res = new ArrayList<>(array.size()+1);
        // 组合历史
        if (array.size() > 0) {
            for (int i = 0; i < array.size(); i++) {
                JSONObject item = array.getJSONObject(i);
                if (item.getLong("timestamp") > ConstantConfig.TWO_HOUR) {
                    continue;
                }
                String content = "";
                if (webhookVo.getCode().equals(item.getString("to"))) {
                    //发给公众号的 role = "user"
                    if ("1".equals(item.getString("msgType"))) {
                        content = item.getJSONObject("text").getString("content");
                    }
                    if ("5".equals(item.getString("msgType"))) {
                        content = item.getJSONObject("content").getString("title");
                    }
                    res.add(new UserChats(UserChats.ROLE_USER,content));
                } else if (webhookVo.getCode().equals(item.getString("from"))){
                    //返回给用户的 role = type
                    content = item.getJSONObject("content").getJSONObject("data").getJSONObject("content").getString("text");
                    res.add(new UserChats(UserChats.getRoleType(type), content));
                }
            }
        }
        // 补充最新问题
        res.add(new UserChats(UserChats.ROLE_USER, webhookVo.getMessages().getTitle()));
        return res;
    }


    public void clearAsyncReplyUnReadNum(JSONObject params){
        long start = System.currentTimeMillis();
        //https://zntchat.t.nxin.com/digitalPeople/clearUnReadNum
        String url = String.format("%s%s", host, clearUnReadNumForAsyncReply);
        String response = HttpClientService.doPostJson(url, null, params.toJSONString(),5L);
        long end = System.currentTimeMillis();
        logger.info("【智农通聊天-zntchat】上报异步回复已读接口：耗时：【{}ms】,参数：{}", end - start, params.getString("messageRound"));

        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                logger.info("【结果成功】【智农通聊天-zntchat】上报异步回复已读接口 ：【{}】,{}", url, response);
            }
            else {
                logger.info("【结果异常】【智农通聊天-zntchat】上报异步回复已读接口 ：【{}】,{}", url, response);
            }
        }
    }



}
