package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.vo.AccountBase;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import com.nxin.chatbot.common.utils.StringUtils;
import jakarta.annotation.Resource;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 智农通 公众号接口
 * chat.i.nxin.com
 * @author slj
 * @date 2023/08/24 10:30
 **/
@Component
@ConfigurationProperties(prefix = "zntservice")
@Data
public class ZntServiceProperties {


    @Resource
    private IMHookProperties imHookProperties;

    @Resource
    private ChatCallbackAppIdResolver chatCallbackAppIdResolver;

    private Logger logger = LoggerFactory.getLogger(ZntServiceProperties.class);
    private String host;
    /**
     * zntservice.findAccountsByName = /account/v5/findAccountsByName.action
     * zntservice.bindChatBot = /account/v5/bindChatBot.action
     */
    private String findAccountsByName;
    private String bindChatBot;

    /**
     * /account/v5/digitalPeopleMessage/callback
     */
    private String callback;

    /**
     * /account/v5/digitalPeopleMessage/callbackV2.action（OpenClaw 主动推送等）
     */
    private String callbackV2;


    /**
     * 1、公众号列表接口
     *
     * @return 数据
     */
    public List<AccountBase> findAccountSampleListByName(String name) {
        long start = System.currentTimeMillis();
        String url = String.format("%s%s?name=%s", host, findAccountsByName, name);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        logger.info("【ZNT服务】公众号列表接口：耗时：【{}ms】,参数：{}", end - start, response);

        List<AccountBase> result = new ArrayList<>();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE) && jsonObject.getJSONArray(Constants.DATA).size() > 0) {
                return JSONArray.parseArray(jsonObject.getString(Constants.DATA), AccountBase.class);
            }
            else {
                logger.info("【结果异常】【ZNT服务】公众号列表接口 ：【{}】,{}", url, response);
            }
        }
        return result;
    }

    /**
     * 2、绑定公众号接口
     *
     * @return Boolean
     */
    public Boolean bindAccountChatBot(String accountId, String isBand) {
        long start = System.currentTimeMillis();
        String url = String.format("%s%s?accountId=%s&isBand=%s", host, bindChatBot, accountId, isBand);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        logger.info("【ZNT】绑定公众号接口：耗时：【{}ms】,参数：{}", end - start, response);

        Boolean result = false;
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getBoolean(Constants.DATA);
            }
            else {
                logger.info("【结果异常】【ZNT】绑定公众号接口：【{}】,{}", url, response);
            }
        }
        return result;
    }

    /**
     * 3.消息回调接口------>【核心】
     */
    public void sendChatCallback(ReplyData replyData) {
        if (replyData == null) {
            return;
        }
        Integer appId = chatCallbackAppIdResolver.resolveAppId(replyData);
        logger.info("sendChatCallback(), appId={}, questionId={}", appId, replyData.getQuestionId());
        if (appId != null) {
            replyData.setAppId(appId);
            imHookProperties.sendIMHookCallback(replyData);
            return;
        }
        long start = System.currentTimeMillis();
        String url = host + callback;
        String response = HttpClientService.doPostJson(url, null, JSONObject.toJSONString(replyData));
        long end = System.currentTimeMillis();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                logger.info("【ZNT消息回调：结果正常】type:{},耗时：【{}ms】,url：【{}】,轮次id:{}", replyData.getType(), end - start, url, replyData.getMessageRound());
            } else {
                logger.info("【ZNT消息回调：结果异常】耗时：【{}ms】,url：【{}】,,轮次id:{},结果:{}", end - start, url, replyData.getMessageRound(), response);
            }
        } else {
            logger.error("【ZNT消息回调】接口异常 耗时：【{}ms】, 参数={}", end - start, replyData);
        }
    }

    /**
     * 4. 数字人消息回调 V2（OpenClaw 主动推送等；不走 im-hook）
     */
    public void sendChatCallbackV2(ReplyData replyData) {
        if (replyData == null) {
            return;
        }
        if (StringUtils.isEmpty(callbackV2)) {
            logger.error("【ZNT消息回调V2】callbackV2 未配置");
            return;
        }
        long start = System.currentTimeMillis();
        String url = host + callbackV2;
        String response = HttpClientService.doPostJson(url, null, JSONObject.toJSONString(replyData));
        long end = System.currentTimeMillis();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                logger.info("【ZNT消息回调V2：结果正常】type={}, elapsedMs={}, url={}, replyId={}",
                        replyData.getType(), end - start, url,
                        replyData.getCustoms() != null ? replyData.getCustoms().getString("replyId") : null);
            } else {
                logger.info("【ZNT消息回调V2：结果异常】elapsedMs={}, url={}, replyId={}, response={}",
                        end - start, url,
                        replyData.getCustoms() != null ? replyData.getCustoms().getString("replyId") : null,
                        response);
            }
        } else {
            logger.error("【ZNT消息回调V2】接口异常 elapsedMs={}, 参数={}", end - start, replyData);
        }
    }


    /**
     * 删除数字人allCodeList cache
     */
    public void clearHumanAllCodeListCacheOfZnt() {
        long start = System.currentTimeMillis();
        String url = String.format("%s/api/chatBot/clear/botCode/list/cache.action", host);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        logger.info("【ZNT】删除数字人allCodeList接口：耗时：【{}ms】,url:【{}】结果：{}", end - start, url, response);
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return;
            }
        }
        throw new RuntimeException("删除智农通数字人allCodeList缓存异常！");
    }

}
