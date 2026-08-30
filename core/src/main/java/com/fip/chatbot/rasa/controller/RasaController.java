package com.nxin.chatbot.rasa.controller;

import com.nxin.chatbot.rasa.service.RasaService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.io.UnsupportedEncodingException;

/**
 * rasa 服务调用
 *
 * @author slj
 * @date 2023/06/06 18:51
 **/
@RestController
@RequestMapping("/api/rasa/v1/")
public class RasaController {

    private final Logger logger = LoggerFactory.getLogger(RasaController.class);


    @Resource
    private RasaService rasaService;


    /**
     * 1、对话接口
     *
     * @param request   request
     * @param webhookVo 对话参数
     * @return 对话信息
     */
    @RequestMapping("webhooks/rest/webhook")
    public SysResult<?> webhook(HttpServletRequest request, @RequestBody WebhookVo webhookVo) throws UnsupportedEncodingException {
        logger.info("【webhook】请求参数【{}】", webhookVo.toString());
        return rasaService.webhook(webhookVo);
    }

    /**
     * 2、Health endpoint of Rasa Server 服务状态
     *
     * @param request request
     * @return 服务状态
     */
    @RequestMapping("health")
    public SysResult<?> HealthEndpoint(HttpServletRequest request) {
        logger.info("【health】请求rasa服务状态");
        return rasaService.HealthEndpoint(System.currentTimeMillis());
    }

    /**
     * 3、Version of Rasa
     *
     * @param request request
     * @return Version
     */
    @RequestMapping("version")
    public SysResult<?> version(HttpServletRequest request) {
        logger.info("【version】请求rasa服务状态");
        return rasaService.version(System.currentTimeMillis());
    }

    /**
     * 4、Status of the Rasa server
     *
     * @param request request
     * @return Status
     */
    @RequestMapping("status")
    public SysResult<?> status(HttpServletRequest request) {
        logger.info("【status】请求rasa服务状态");
        return rasaService.status(System.currentTimeMillis());
    }


}
