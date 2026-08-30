package com.nxin.chatbot.rasa.service;

import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;


/**
 * rasa 服务调用
 *
 * @author slj
 */
public interface RasaService {

    /**
     * 1、对话接口
     *
     * @param webhookVo 参数
     * @return 对话结果
     */
    SysResult<?> webhook(WebhookVo webhookVo);

    /**
     * 2、Health endpoint of Rasa Server  服务状态
     *
     * @param ts ts
     * @return 服务状态
     */
    SysResult<?> HealthEndpoint(long ts);

    /**
     * 3、Version of Rasa
     *
     * @param ts ts
     * @return version
     */
    SysResult<?> version(long ts);

    /**
     * 4、Status of the Rasa server
     *
     * @param ts ts
     * @return status
     */
    SysResult<?> status(long ts);


    /**
     * 5、Retrieve a conversations tracker
     * http://localhost:5005/conversations/{conversation_id}/tracker
     *
     * @param webhookVo webhookVo
     * @return tracker
     */
    SysResult<?> getConversationsTracker(WebhookVo webhookVo);

    /**
     * 6、Append events to a tracker
     * http://localhost:5005/conversations/{conversation_id}/tracker/events
     *
     * @param webhookVo webhookVo
     * @return tracker
     * */
    SysResult<?> appendEventToTracker(WebhookVo webhookVo);

}
