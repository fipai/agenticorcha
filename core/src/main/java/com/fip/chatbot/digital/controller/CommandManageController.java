package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.service.CommandService;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 指令管理
 *
 * @author slj
 * @date 2023/08/09 15:50
 **/
@RestController
@RequestMapping("/api/manage/v1/command")
@Slf4j
public class CommandManageController extends BaseController {

    @Resource
    private CommandService commandService;


    /**
     * 新增指令分类
     *
     * @param commandGroup
     * @return
     */
    @PostMapping("/group/add")
    public SysResult<?> addCommandGroup(@RequestBody CommandGroup commandGroup) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】创建指令分类：【{}】", userId, commandGroup);
        return commandService.addGroup(userId, commandGroup);
    }

    /**
     * 更新指令分类
     *
     * @param commandGroup
     * @return
     */
    @PutMapping("/group/update")
    public SysResult<?> updateCommandGroup(@RequestBody CommandGroup commandGroup) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】更新指令分类：【{}】", userId, commandGroup);
        return commandService.updateGroup(userId, commandGroup);
    }

    /**
     * 删除令分类
     *
     * @param groupId
     * @return
     */
    @DeleteMapping("/group/{groupId}/delete")
    public SysResult<?> addCommandGroup(@PathVariable Long groupId) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】删除指令分类：【{}】", userId, groupId);
        return commandService.deleteGroup(userId, groupId);
    }

    /**
     * 查询分类列表
     *
     * @param commandGroup
     * @return
     */
    @GetMapping("/group/list")
    public SysResult<?> selectCommandGroupList(CommandGroup commandGroup) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】查询指令分类：【{}】", userId, commandGroup);
        return commandService.selectGroupList(userId, commandGroup);
    }


    /**
     * 新增指令
     *
     * @param command
     * @return
     */
    @PostMapping("/add")
    public SysResult<?> addCommand(@RequestBody @Validated Command command) {
        UserVo casLoginUser = getCasLoginUser();
        log.info("用户:【{}】创建指令：【{}】", casLoginUser.getBoId(), command);
        String name = StringUtils.isNoneBlank(casLoginUser.getName()) ? casLoginUser.getName() : casLoginUser.getLoginName();
        return commandService.add(Long.valueOf(casLoginUser.getBoId()), name, command);
    }

    /**
     * 更新指令
     *
     * @param command
     * @return
     */
    @PutMapping("/update")
    public SysResult<?> updateCommand(@RequestBody Command command) {
        UserVo casLoginUser = getCasLoginUser();
        log.info("用户:【{}】更新指令：【{}】", casLoginUser.getBoId(), command);
        String name = StringUtils.isNoneBlank(casLoginUser.getName()) ? casLoginUser.getName() : casLoginUser.getLoginName();
        return commandService.update(Long.valueOf(casLoginUser.getBoId()), name, command);
    }

    /**
     * 删除
     *
     * @param id
     * @return
     */
    @DeleteMapping("/{id}/delete")
    public SysResult<?> addCommand(@PathVariable Long id) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】删除指令：【{}】", userId, id);
        return commandService.delete(userId, id);
    }

    /**
     * 查询指令分页列表
     *
     * @param manageCommandParam
     * @return
     */
    @GetMapping("/pageList")
    public SysResult<?> selectCommandPageList(ManageCommandParam manageCommandParam) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】查询指令分页列表：【{}】", userId, manageCommandParam);
        return commandService.selectPageList(userId, manageCommandParam);
    }

    /**
     * 查询所有的指令（json）
     *
     * @return
     */
    @GetMapping("/group/json/allList")
    public SysResult<?> selectCommandGroupJsonList(@RequestParam(required = false) Integer commandType) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】查询指令json列表", userId);
        return commandService.selectCommandGroupJsonList(userId, commandType);
    }


}
