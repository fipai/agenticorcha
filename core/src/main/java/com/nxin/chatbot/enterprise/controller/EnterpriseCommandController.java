package com.nxin.chatbot.enterprise.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.enums.DigitalCommandTypeEnum;
import com.nxin.chatbot.digital.service.CommandService;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import com.nxin.chatbot.enterprise.support.EnterpriseBindingScopeSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 企业端常用指令。
 */
@RestController
@RequestMapping("/api/ent/v1/command/")
public class EnterpriseCommandController extends EnterpriseBaseController {

    @Resource
    private CommandService commandService;
    @Resource
    private EnterpriseBindingScopeSupport bindingScopeSupport;

    @GetMapping("pageList")
    public SysResult<?> pageList(HttpServletRequest request, ManageCommandParam param) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        ManageCommandParam query = param != null ? param : new ManageCommandParam();
        query.setEnterpriseId(org.enterpriseId());
        query.setGroupOrgId(org.groupId());
        query.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
        return commandService.selectPageList(boId, query);
    }

    /** stub 兼容 */
    @PostMapping("list")
    public SysResult<?> listCompat(HttpServletRequest request, @RequestBody(required = false) ManageCommandParam param) {
        return pageList(request, param);
    }

    @GetMapping("group/list")
    public SysResult<?> groupList(HttpServletRequest request, CommandGroup group) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        CommandGroup query = group != null ? group : new CommandGroup();
        query.setEnterpriseId(org.enterpriseId());
        query.setGroupOrgId(org.groupId());
        query.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
        return commandService.selectGroupList(boId, query);
    }

    @GetMapping("group/json/allList")
    public SysResult<?> groupJsonAllList(HttpServletRequest request,
        @RequestParam(required = false) Integer commandType) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        CommandGroup query = new CommandGroup();
        query.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
        query.setEnterpriseId(org.enterpriseId());
        query.setGroupOrgId(org.groupId());
        SysResult<?> result = commandService.selectGroupList(boId, query);
        if (result == null || result.isFail() || !(result.getData() instanceof List<?> raw)) {
            return result != null ? result : SysResult.success(List.of());
        }
        List<JSONObject> mapped = new ArrayList<>();
        for (Object item : raw) {
            if (!(item instanceof CommandGroup g)) {
                continue;
            }
            JSONObject row = new JSONObject();
            row.put("code", g.getGroupId());
            row.put("name", g.getName());
            mapped.add(row);
        }
        return SysResult.success(mapped);
    }

    @PostMapping("add")
    public SysResult<?> add(HttpServletRequest request, @RequestBody @Validated Command command) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        String name = requireLoginUserName();
        if (command != null) {
            command.setEnterpriseId(org.enterpriseId());
            command.setGroupOrgId(org.groupId());
            command.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
            if (command.getGroupId() != null) {
                bindingScopeSupport.assertCommandGroupOwned(command.getGroupId(), org);
            }
        }
        return commandService.add(boId, name, command);
    }

    @PutMapping("update")
    public SysResult<?> update(HttpServletRequest request, @RequestBody Command command) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        String name = requireLoginUserName();
        if (command != null) {
            bindingScopeSupport.assertCommandOwned(command.getId(), org);
            command.setEnterpriseId(org.enterpriseId());
            command.setGroupOrgId(org.groupId());
            command.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
            if (command.getGroupId() != null) {
                bindingScopeSupport.assertCommandGroupOwned(command.getGroupId(), org);
            }
        }
        return commandService.update(boId, name, command);
    }

    @DeleteMapping("{id}/delete")
    public SysResult<?> delete(HttpServletRequest request, @PathVariable("id") Long id) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        bindingScopeSupport.assertCommandOwned(id, org);
        return commandService.delete(boId, id);
    }

    @PostMapping("group/add")
    public SysResult<?> addGroup(HttpServletRequest request, @RequestBody CommandGroup group) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        if (group != null) {
            group.setEnterpriseId(org.enterpriseId());
            group.setGroupOrgId(org.groupId());
            group.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
        }
        return commandService.addGroup(boId, group);
    }

    @PutMapping("group/update")
    public SysResult<?> updateGroup(HttpServletRequest request, @RequestBody CommandGroup group) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        if (group != null) {
            bindingScopeSupport.assertCommandGroupOwned(group.getGroupId(), org);
            group.setEnterpriseId(org.enterpriseId());
            group.setGroupOrgId(org.groupId());
            group.setCommandType(DigitalCommandTypeEnum.COMMON.getValue());
        }
        return commandService.updateGroup(boId, group);
    }

    @DeleteMapping("group/{groupId}/delete")
    public SysResult<?> deleteGroup(HttpServletRequest request, @PathVariable("groupId") Long groupId) {
        EnterpriseOrgContext org = requireOrgContext(request, new EnterpriseBizEnvParam());
        Long boId = requireLoginBoId(request);
        requirePermi(boId, org, EnterpriseMenuPermissionSupport.PERM_COMMAND);
        bindingScopeSupport.assertCommandGroupOwned(groupId, org);
        return commandService.deleteGroup(boId, groupId);
    }
}
