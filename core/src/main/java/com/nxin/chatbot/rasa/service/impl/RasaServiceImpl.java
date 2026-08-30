package com.nxin.chatbot.rasa.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.RasaProperties;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.rasa.service.RasaService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * rasa 服务调用
 *
 * @author slj
 * @date 2023/06/06 18:50
 **/
@Service
public class RasaServiceImpl implements RasaService {


    private static final Logger logger = LoggerFactory.getLogger(RasaServiceImpl.class);

    @Resource
    private RasaProperties rasaProperties;


    /**
     * 1、对话接口
     *
     * @param webhookVo 参数
     * @return 对话结果
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo) {
        String rasaResult = HttpClientService.doPostJson(rasaProperties.getHost() + rasaProperties.getWebhookUrl(), null, JSON.toJSONString(webhookVo));
        logger.info("【webhook】:【{}】：rasa：{},返回结果：{}", webhookVo.getTs(), rasaProperties.getHost(), JSON.parseArray(rasaResult));
        JSONArray res = JSON.parseArray(rasaResult);

        if (res.size() > 1) {
            for (int i = 0; i < res.size(); i++) {
                if (i==0) {
                    continue;
                }
                JSONObject item = res.getJSONObject(i);
                if (item.containsKey("custom")) {
                    res.getJSONObject(0).put("custom",item.get("custom"));
                }
            }
            List<Object> subResult = res.subList(0,1);
            return SysResult.success(Constants.SUCCESS, "webhook success", subResult);
        }

        return SysResult.success(Constants.SUCCESS, "webhook success", res);
    }

    /**
     * 2、Health endpoint of Rasa Server  服务状态
     *
     * @return 服务状态
     */
    @Override
    public SysResult<?> HealthEndpoint(long ts) {
        String rasaResult = HttpClientService.doGet(rasaProperties.getHost(), null);
        logger.info("【HealthEndpoint】:【{}】：rasa返回结果：{}", ts, rasaResult);
        return SysResult.success(rasaResult);
    }

    /**
     * 3、Version of Rasa
     *
     * @return version
     */
    @Override
    public SysResult<?> version(long ts) {
        String rasaResult = HttpClientService.doGet(rasaProperties.getHost() + "version", null);
        logger.info("【version】:【{}】：rasa返回结果：{}", ts, rasaResult);
        return SysResult.success(rasaResult);
    }

    /**
     * 4、Status of the Rasa server
     *
     * @return status
     */
    @Override
    public SysResult<?> status(long ts) {
        String rasaResult = HttpClientService.doGet(rasaProperties.getHost() + "status", null);
        logger.info("【status】:【{}】：rasa返回结果：{}", ts, rasaResult);
        return SysResult.success(rasaResult);
    }

    /**
     * 5、Retrieve a conversations tracker
     * http://localhost:5005/conversations/{conversation_id}/tracker
     *
     * @param webhookVo webhookVo
     * @return tracker
     */
    @Override
    public SysResult<?> getConversationsTracker(WebhookVo webhookVo) {
        String url = String.format("conversations/%s/tracker", webhookVo.getSender());
        String rasaResult = HttpClientService.doGet(rasaProperties.getHost() + url, null);
        logger.info("【tracker】:【{}】：rasa返回结果：{}", webhookVo.getTs(), rasaResult);
        return SysResult.success(rasaResult);
    }

    /**
     * 6、Append events to a tracker
     * http://localhost:5005/conversations/{conversation_id}/tracker/events
     * https://rasa.com/docs/rasa/pages/http-api#operation/addConversationTrackerEvents
     *
     * @param webhookVo webhookVo
     * @return tracker
     */
    @Override
    public SysResult<?> appendEventToTracker(WebhookVo webhookVo) {

        if (StringUtils.isEmpty(webhookVo.getConversationId())) {
            logger.info(webhookVo.getConversationId());
        }


        return null;
    }
}
