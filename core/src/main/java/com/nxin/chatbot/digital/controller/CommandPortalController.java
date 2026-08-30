package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.service.CommandService;
import com.nxin.chatbot.digital.vo.CommandParam;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 指令portal
 *
 * @author slj
 * @date 2023/08/09 15:50
 **/
@RestController
@RequestMapping("/api/portal/v1/command")
@Slf4j
public class CommandPortalController extends BaseController {

    @Resource
    private CommandService commandService;


    @GetMapping("/match/list")
    public SysResult<?> selectMatchCommandList(CommandParam commandParam, @RequestParam("boId") Long boId){
        log.info("查询匹配的指令列表，userId:【{}】, commandParam:【{}】", boId, commandParam);
      return commandService.selectListByGroupIdsStr(boId, commandParam);
    }

    @GetMapping("/group/list")
    public SysResult<?> selectGroupCommandList(@RequestParam("boId") Long boId) {
        log.info("查询指令分类列表，userId:【{}】", boId);
        return commandService.selectPortalAllGroupListWithCache(boId);
    }


    @GetMapping("/useNum/update")
    public SysResult<?> updateUseNum(@RequestParam(name = "boId",required = false) Long boId, @RequestParam("commandId") Long commandId) {
        log.info("更新指令使用次数，boId:【{}】，commandId:【{}】", boId, commandId);
        return commandService.updateUseNum(boId, commandId);
    }

    /**
     * 数字人指令列表平铺
     * @param commandParam
     * @return
     */
    @RequestMapping("/list/byHumanId")
    public SysResult<?> selectHumanCommandList(@RequestBody CommandParam commandParam){
        log.info("查询数字人的指令列表， commandParam:【{}】",  commandParam);
        Long humanId = commandParam.getHumanId();
        if (null == humanId){
            return SysResult.fail("数字人id不能为空");
        }
        return commandService.selectHumanCommendList(commandParam);
    }
    /**
     * ai.nxin.com首页
     * @param commandType
     * @return
     */
    @RequestMapping("/homePage/byCommandType/{commandType}")
    public SysResult<?> selectHomePage(@PathVariable("commandType") Integer commandType){
        log.info("查询数字人的homePage， commandType:【{}】",  commandType);
        return commandService.selectHomePage(commandType);
    }


    /**
     * ai.nxin.com首页
     * @param humanCode
     * @return
     */
    @RequestMapping("/homePage/{humanCode}")
    public SysResult<?> selectHomePageV2(@PathVariable("humanCode") String humanCode){
        log.info("查询数字人的homePage， humanCode:【{}】",  humanCode);
        return commandService.selectHomePageV2(humanCode);
    }



}
