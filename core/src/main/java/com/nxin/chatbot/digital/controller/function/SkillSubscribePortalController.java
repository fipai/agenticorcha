package com.nxin.chatbot.digital.controller.function;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeCommandParam;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeQueryParam;
import com.nxin.chatbot.digital.service.function.SkillSubscribeService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门户技能订阅 API（与权限中心开通无关）。
 * <p>路径前缀：{@code /api/portal/v1/skill/subscribe}</p>
 */
@RestController
@RequestMapping("/api/portal/v1/skill/subscribe")
public class SkillSubscribePortalController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(SkillSubscribePortalController.class);

    @Resource
    private SkillSubscribeService skillSubscribeService;

    @PostMapping("")
    public SysResult<?> subscribe(@RequestBody SkillSubscribeCommandParam param) {
        Long boId = getLoginUserBoId();
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("[skill-subscribe] subscribe param={} boId={}", param, boId);
        return skillSubscribeService.subscribe(boId, param);
    }

    @PostMapping("/unsubscribe")
    public SysResult<?> unsubscribe(@RequestBody SkillSubscribeCommandParam param) {
        Long boId = getLoginUserBoId();
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("[skill-subscribe] unsubscribe param={} boId={}", param, boId);
        return skillSubscribeService.unsubscribe(boId, param);
    }

    @PostMapping("/status")
    public SysResult<?> status(@RequestBody SkillSubscribeQueryParam param) {
        Long boId = getLoginUserBoId();
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || param.getSkillId() == null) {
            return SysResult.fail("skillId不能为空");
        }
        return SysResult.success(skillSubscribeService.getSubscribeStatus(boId, param));
    }

    @PostMapping("/status/batch")
    public SysResult<?> statusBatch(@RequestBody SkillSubscribeQueryParam param) {
        Long boId = getLoginUserBoId();
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || CollectionUtils.isEmpty(param.getSkillIds())) {
            return SysResult.fail("skillIds不能为空");
        }
        if (param.getSkillIds().size() > ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE) {
            return SysResult.fail("skillIds数量不能超过" + ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE);
        }
        return SysResult.success(skillSubscribeService.batchSubscribeStatus(boId, param));
    }

    @PostMapping("/count")
    public SysResult<?> count(@RequestBody SkillSubscribeQueryParam param) {
        if (param == null || param.getSkillId() == null) {
            return SysResult.fail("skillId不能为空");
        }
        return SysResult.success(skillSubscribeService.getSubscribeCount(param.getSkillId()));
    }

    @PostMapping("/count/batch")
    public SysResult<?> countBatch(@RequestBody SkillSubscribeQueryParam param) {
        if (param == null || CollectionUtils.isEmpty(param.getSkillIds())) {
            return SysResult.fail("skillIds不能为空");
        }
        if (param.getSkillIds().size() > ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE) {
            return SysResult.fail("skillIds数量不能超过" + ConstantsSystem.FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE);
        }
        return SysResult.success(skillSubscribeService.batchSubscribeCount(param.getSkillIds()));
    }
}
