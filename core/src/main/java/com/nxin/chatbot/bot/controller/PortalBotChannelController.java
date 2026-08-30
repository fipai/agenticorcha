package com.nxin.chatbot.bot.controller;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 前台：大模型bot 接口
 *
 * @author slj
 * @date 2025/05/06 14:25
 **/
@RestController
@RequestMapping("/api/portal/v1/bot/")
public class PortalBotChannelController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PortalBotChannelController.class);


    @Resource
    private BotChannelService botChannelService;

    /**
     * 7、管理：获取默认通道列表
     *
     * @param request    request
     *
     */
    @GetMapping("channel/default/list")
    public SysResult<?> getDefaultBotChannelList(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        BotChannel botChannel = new BotChannel();
        botChannel.getParams().put("userId", boId);
        return SysResult.success(botChannelService.getDefaultBotChannelList(botChannel));
    }
}
