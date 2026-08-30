package com.nxin.chatbot.bot.controller;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 管理：大模型bot 接口
 *
 * @author slj
 * @date 2023/08/08 16:56
 **/
@RestController
@RequestMapping("/api/manage/v1/bot/")
public class BotChannelController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(BotChannelController.class);


    @Resource
    private BotChannelService botChannelService;

    /**
     * 1、管理：列表查询接口
     *
     * @param request    request
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    @PostMapping("channel/list")
    public SysResult<?> getBotChannelList(HttpServletRequest request, @RequestBody BotChannel botChannel) {
        Long boId = getLoginUserBoId(request);
        botChannel.getParams().put("userId", boId);
        return botChannelService.getBotChannelList(botChannel);
    }

    /**
     * 2、管理：新增接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    @PostMapping("channel/add")
    public SysResult<?> addBotChannel(@RequestBody @Valid BotChannel botChannel) {
        UserVo userVo = getCasLoginUser();
        botChannel.getParams().put("userId", userVo.getBoId());
        botChannel.getParams().put("userName", userVo.getShowName());
        try {
            return botChannelService.addBotChannel(botChannel);
        } catch (RuntimeException e) {
            logger.error("新增模型通道异常：{}", e.getMessage());
            return SysResult.fail("新增模型通道异常");
        }
    }

    /**
     * 3、管理：编辑接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    @PostMapping("channel/update")
    public SysResult<?> updateBotChannel(@RequestBody BotChannel botChannel) {
        UserVo userVo = getCasLoginUser();
        botChannel.getParams().put("userId", userVo.getBoId());
        botChannel.getParams().put("userName", userVo.getShowName());
        try {
            return botChannelService.updateBotChannel(botChannel);
        } catch (RuntimeException e) {
            logger.error("编辑模型通道异常：{}", e.getMessage());
            return SysResult.fail("编辑模型通道异常");
        }
    }

    /**
     * 4、管理：删除接口
     *
     * @param request request
     * @param ids     模型通道id 列表
     * @return 模型通道
     */
    @PostMapping("channel/delete")
    public SysResult<?> deleteBotChannel(HttpServletRequest request, @RequestBody List<Long> ids) {
        UserVo userVo = getCasLoginUser();
        Long boId = getLoginUserBoId(request);
        String userName = userVo.getShowName();
        try {
            return botChannelService.deleteBotChannel(ids, boId, userName);
        } catch (RuntimeException e) {
            logger.error("删除模型通道异常：{}", e.getMessage());
            return SysResult.fail("删除模型通道异常");
        }
    }

    /**
     * 5、管理：详情查询接口
     *
     * @param id 模型通道id
     * @return 详情
     */
    @GetMapping("channel/{id}/info")
    public SysResult<?> getDigitalHuman(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询模型通道 id={}", boId, id);
        BotChannel botChannel = botChannelService.getBotChannelCache(id);
        if (null == botChannel) {
            return SysResult.fail("不存在此模型通道");
        }
//        botChannel.setAppKey(DesensitizedUtils.desensitizedStr(botChannel.getAppKey(), 8, 4));
        return SysResult.success(botChannel);
    }

    /**
     * 6、管理：列表查询接口 -不分页 简单返回
     *
     * @param request    request
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    @PostMapping("channel/sample/list")
    public SysResult<?> getBotChannelSampleList(HttpServletRequest request, @RequestBody BotChannel botChannel) {
        Long boId = getLoginUserBoId(request);
        botChannel.getParams().put("userId", boId);
        return botChannelService.getBotChannelSampleList(botChannel);
    }

    /**
     * 仅更新通道备注
     */
    @PutMapping("channel/remark")
    public SysResult<?> updateBotChannelRemark(@RequestBody BotChannel botChannel) {
        UserVo userVo = getCasLoginUser();
        botChannel.getParams().put("userId", userVo.getBoId());
        botChannel.getParams().put("userName", userVo.getShowName());
        try {
            return botChannelService.updateBotChannelRemark(botChannel);
        } catch (RuntimeException e) {
            logger.error("更新通道备注异常：{}", e.getMessage());
            return SysResult.fail("更新通道备注异常");
        }
    }
}
