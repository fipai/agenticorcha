package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.service.CommandService;
import com.nxin.chatbot.digital.vo.CommandAiBrainRequest;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.validation.annotation.Validated;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 大脑常用指令（门户）。
 */
@RestController
@RequestMapping("/api/portal/v1/command/ai-brain")
@Slf4j
public class CommandAiBrainPortalController extends BaseController {

    @Resource
    private CommandService commandService;

    @GetMapping("/group/list")
    public SysResult<?> listGroups(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            log.warn("CommandAiBrainPortalController.listGroups fail: 用户未登录");
            return SysResult.fail("用户未登录");
        }
        log.info("listAiBrainCommandGroups boId={}", boId);
        return commandService.listAiBrainCommandGroups(boId);
    }

    @GetMapping("/list")
    public SysResult<?> listCommands(HttpServletRequest request,
        @RequestParam(name = "groupId", required = false) Long groupId,
        @RequestParam(name = "keyword", required = false) String keyword) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            log.warn("CommandAiBrainPortalController.listCommands fail: 用户未登录, groupId={}, keyword={}", groupId, keyword);
            return SysResult.fail("用户未登录");
        }
        log.info("listAiBrainCommands boId={}, groupId={}, keyword={}", boId, groupId, keyword);
        return commandService.listAiBrainCommands(boId, groupId, keyword);
    }

    @PostMapping("/create")
    public SysResult<?> create(HttpServletRequest request,
        @Validated(CommandAiBrainRequest.AiBrainCreate.class) @RequestBody CommandAiBrainRequest body) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            log.warn("CommandAiBrainPortalController.create fail: 用户未登录, name={}", body != null ? body.getName() : null);
            return SysResult.fail("用户未登录");
        }
        String userName = resolveUserName(request);
        log.info("createAiBrainUserCommand boId={}, name={}", boId, body.getName());
        return commandService.createAiBrainUserCommand(boId, userName, body);
    }

    @PutMapping
    public SysResult<?> update(HttpServletRequest request,
        @Validated(CommandAiBrainRequest.AiBrainUpdate.class) @RequestBody CommandAiBrainRequest body) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            log.warn("CommandAiBrainPortalController.update fail: 用户未登录, commandId={}", body != null ? body.getId() : null);
            return SysResult.fail("用户未登录");
        }
        String userName = resolveUserName(request);
        log.info("updateAiBrainUserCommand boId={}, id={}", boId, body.getId());
        return commandService.updateAiBrainUserCommand(boId, userName, body);
    }

    @DeleteMapping("/{id}")
    public SysResult<?> delete(HttpServletRequest request, @PathVariable("id") Long id) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            log.warn("CommandAiBrainPortalController.delete fail: 用户未登录, commandId={}", id);
            return SysResult.fail("用户未登录");
        }
        log.info("deleteAiBrainUserCommand boId={}, id={}", boId, id);
        return commandService.deleteAiBrainUserCommand(boId, id);
    }

    private String resolveUserName(HttpServletRequest request) {
        UserVo user = getLoginUser(request);
        if (user == null) {
            return "";
        }
        return StringUtils.isNotBlank(user.getName()) ? user.getName() : StringUtils.defaultString(user.getLoginName(), "");
    }
}
