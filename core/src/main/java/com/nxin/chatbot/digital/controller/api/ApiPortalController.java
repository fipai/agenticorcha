package com.nxin.chatbot.digital.controller.api;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门户对外开放接口（数字人等）。
 */
@RestController
@RequestMapping("/api/portal/v1/external/")
public class ApiPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(ApiPortalController.class);

    @Resource
    private DigitalHumanService digitalHumanService;

    /**
     * 按公众号 account_id 查询有效数字人基本信息列表（Redis 分布式缓存）；无匹配时 data 为空数组。
     *
     * @param accountId 公众号 account_id
     */
    @GetMapping("digital-human/by-account-id")
    public SysResult<?> listDigitalHumanBriefByAccountId(@RequestParam("accountId") Long accountId) {
        if (accountId == null || accountId <= 0) {
            return SysResult.fail("accountId 无效");
        }
        try {
            return SysResult.success(
                    digitalHumanService.listPortalDigitalHumanBriefByAccountIdFromCacheOrDb(accountId));
        } catch (RuntimeException e) {
            logger.error("按 account_id 查询数字人列表异常, accountId={}", accountId, e);
            return SysResult.fail("查询失败");
        }
    }
}
