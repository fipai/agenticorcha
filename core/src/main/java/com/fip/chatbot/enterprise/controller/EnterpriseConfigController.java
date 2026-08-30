package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.usagequota.service.PrivatizationOpenService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户端开通配置：按当前选中企业拉取，不依赖 BizEnv Token。
 * <p>鉴权：CAS 登录即可；企业身份由查询参数 {@code enterpriseId} 指定。
 */
@RestController
@RequestMapping("/api/ent/v1/config")
public class EnterpriseConfigController extends BaseController {

    @Resource
    private PrivatizationOpenService privatizationOpenService;

    /**
     * 拉取当前选中企业的最新有效开通配置（权限/属性开关/数字人/配额包用量等）。
     *
     * @param enterpriseId 当前选中企业 ID（必填）
     * @param groupId      可选；企业无独立开通时回退查所属集团开通
     */
    @GetMapping
    public SysResult<?> getConfig(HttpServletRequest request,
                                  @RequestParam("enterpriseId") String enterpriseId,
                                  @RequestParam(value = "groupId", required = false) String groupId) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        if (StringUtils.isBlank(enterpriseId)) {
            return SysResult.fail("enterpriseId 不能为空");
        }
        return privatizationOpenService.getConfigBySelectedEnterprise(enterpriseId, groupId);
    }
}
