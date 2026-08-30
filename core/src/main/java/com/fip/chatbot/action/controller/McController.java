package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.domain.SmsMessageParams;
import com.nxin.chatbot.llm.domain.ZntAccountMessageParams;
import com.nxin.chatbot.message.service.MessageService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.enums.ExceptionCodeEnum;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;


/**
 * 消息中心
 *
 * @author wenyongyuan
 * @date 2024/03/18 18:50:03
 **/
@RestController
@RequestMapping("/api/mc/v1/")
public class McController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(McController.class);
    @Resource
    private MessageService messageService;

    /**
     * 发送短信
     *
     * @param params 参数
     * @return 结果
     */
    @PostMapping("sms/send")
    public SysResult<?> sendFarmAlarm(@RequestBody SmsMessageParams params) {
        logger.info("发送短信，请求参数：【{}】", params);
        String groupId = params.getGroupId();
        if (StringUtils.isBlank(groupId)) {
            logger.warn("发送短信，集团id参数为空：【{}】", params);
            return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP.getCode(), ExceptionCodeEnum.REQUIRE_GROUP.getDesc());
        }
        String name = params.getName();
        String mobilePhone = params.getMobilePhone();
        if (StringUtils.isBlank(name) && StringUtils.isBlank(mobilePhone)) {
            logger.warn("发送短信，姓名和手机号同时为空：【{}】", params);
            return SysResult.fail("姓名和手机号不能同时为空！");
        }
        String content = params.getContent();
        if (StringUtils.isBlank(content)){
            logger.warn("发送短信，内容为空：【{}】", params);
            return SysResult.fail("内容不能为空！");
        }
        return messageService.sendSmsWithNameOrPhone(params);
    }


    /**
     * 推送智农通消息
     *
     * @param params 参数
     * @return 结果
     */
    @PostMapping("znt/accountMsg/send")
    public SysResult<?> sendZntAccountMsg(@RequestBody ZntAccountMessageParams params) {
        logger.info("发送智农通公众号消息，请求参数：【{}】", params);
        String groupId = params.getGroupId();
        if (StringUtils.isBlank(groupId)) {
            logger.warn("发送短信，集团id参数为空：【{}】", params);
            return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP.getCode(), ExceptionCodeEnum.REQUIRE_GROUP.getDesc());
        }
        String name = params.getName();
        String receiverUserId = params.getReceiverUserId();
        if (StringUtils.isBlank(name) && StringUtils.isBlank(receiverUserId)) {
            logger.warn("发送短信，接受者姓名和id同时为空：【{}】", params);
            return SysResult.fail("接受者姓名和id不能同时为空！");
        }
        String content = params.getContent();
        if (StringUtils.isBlank(content)){
            logger.warn("发送短信，内容为空：【{}】", params);
            return SysResult.fail("内容不能为空！");
        }
        return messageService.sendZntAccountMsgWithName(params);
    }

}
