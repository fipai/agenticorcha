package com.fip.chatbot.user.controller.controller;

import com.fip.chatbot.common.usercenter.ActionResult;
import com.fip.chatbot.common.usercenter.OrgDetail;
import com.fip.chatbot.common.usercenter.UserDirectoryClient;
import com.fip.chatbot.action.service.GatewayService;
import com.fip.chatbot.action.vo.UserQueryParamRecord;
import com.fip.chatbot.common.base.BaseController;
import com.fip.chatbot.common.utils.StringUtils;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Map;


/**
 * 用户相关
 */
@RestController
@RequestMapping("/api/manage/v1/user/")
@Slf4j
public class UserManageController extends BaseController {

    @Resource
    private GatewayService gatewayService;

    @Resource
    private UserDirectoryClient userCenterClient;


    /**
     * 管理：查询用户
     *
     * @param request
     * @param userQueryParamRecord
     * @return
     * @throws
     */
    @PostMapping("uc/search")
    public SysResult<?> searchUser(HttpServletRequest request, @RequestBody UserQueryParamRecord userQueryParamRecord) throws URISyntaxException {
        Long boId = getLoginUserBoId(request);
        log.info("用户 {} 查询 users, userQueryParamRecord:{}", boId, userQueryParamRecord);
        return gatewayService.searchUser(userQueryParamRecord);
    }

    /**
     * 管理端按企业 ID 查组织基础信息（服务凭证，不校验当前用户是否为企业成员）。
     * 替代开放平台 {@code nxin.usercenter.org.detail.get}（成员无权限会返回 20010）。
     */
    @GetMapping("org/detail")
    public SysResult<?> getOrgDetailById(HttpServletRequest request, @RequestParam("id") String id) {
        Long boId = getLoginUserBoId(request);
        String raw = StringUtils.trimToEmpty(id);
        if (!raw.matches("\\d{5,19}")) {
            return SysResult.fail("企业ID无效");
        }
        long orgId;
        try {
            orgId = Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return SysResult.fail("企业ID无效");
        }
        log.info("用户 {} 查询企业详情 orgId={}", boId, orgId);
        ActionResult<OrgDetail> result = userCenterClient.getOrgDetail(orgId);
        if (result == null || result.getData() == null) {
            log.info("企业不存在或查询失败 orgId={}, err={}", orgId, result != null ? result.getError() : "null");
            return SysResult.success(null);
        }
        OrgDetail detail = result.getData();
        Map<String, Object> data = new LinkedHashMap<>(8);
        // 企业 ID 以字符串返回，避免前端 Number 精度丢失
        String idStr = StringUtils.isNotBlank(detail.getIdStr()) ? detail.getIdStr() : String.valueOf(detail.getId());
        data.put("id", idStr);
        data.put("name", detail.getName());
        data.put("shortName", detail.getShortName());
        data.put("orgType", detail.getOrgType());
        // 所属集团（开通台 ENTERPRISE 授额/配置用）
        long groupId = detail.getGroupId();
        data.put("groupId", groupId > 0 ? String.valueOf(groupId) : "");
        data.put("groupName", detail.getGroupName());
        return SysResult.success(data);
    }


}
