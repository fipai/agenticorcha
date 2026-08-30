package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.system.dao.SysMenuDao;
import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/**
 * 企业端菜单权限码校验（A-06）：对齐 getInfo 装载路径（sys_menu.permission + 企联网 qlw_menu_id）。
 * <p>当 aisi 菜单尚未回填 {@code qlw_menu_id} 时：菜单行存在即放行（与当前动态路由可空绑定一致），
 * 回填后按企联网结果强制校验。
 */
@Component
public class EnterpriseMenuPermissionSupport {

    private static final Logger log = LoggerFactory.getLogger(EnterpriseMenuPermissionSupport.class);

    public static final String PERM_HUMAN = "aisi:human:list";
    public static final String PERM_SKILL = "aisi:skill:list";
    public static final String PERM_TOOL = "aisi:tool:list";
    public static final String PERM_COMMAND = "aisi:command:list";
    public static final String PERM_KNOWLEDGE = "aisi:knowledge:list";
    public static final String PERM_STATISTICS = "aisi:statistics:list";
    public static final String PERM_MCP = "aisi:mcp:list";
    public static final String PERM_AGENT = "aisi:agent:list";
    public static final String PERM_MODEL = "aisi:model:list";

    @Resource
    private SysMenuDao sysMenuDao;
    @Resource
    private QlwApiService qlwApiService;

    public void requirePermi(Long boId, EnterpriseOrgContext org, String permission) {
        if (boId == null) {
            throw new EnterpriseForbiddenException("未登录或登录已失效");
        }
        if (StringUtils.isBlank(permission)) {
            throw new EnterpriseForbiddenException("权限码不能为空");
        }
        SysMenu menu = findMenuByPermission(permission);
        if (menu == null) {
            throw new EnterpriseForbiddenException("无菜单权限：" + permission);
        }
        String qlwMenuId = menu.getQlwMenuId();
        if (StringUtils.isBlank(qlwMenuId)) {
            log.debug("aisi 权限 {} 尚未绑定 qlw_menu_id，暂按菜单存在放行", permission);
            return;
        }
        String enterpriseId = org == null || org.enterpriseId() == null
            ? null
            : String.valueOf(org.enterpriseId());
        Map<String, QlwPermissionCheckResultVo> map = qlwApiService.checkQlwPermissionList(
            String.valueOf(boId), enterpriseId, qlwMenuId);
        if (map == null || map.isEmpty() || map.get(qlwMenuId) == null) {
            throw new EnterpriseForbiddenException("无菜单权限：" + permission);
        }
        QlwPermissionCheckResultVo item = map.get(qlwMenuId);
        try {
            if (Integer.parseInt(item.getCDictCode()) <= 0) {
                throw new EnterpriseForbiddenException("无菜单权限：" + permission);
            }
        } catch (NumberFormatException ex) {
            throw new EnterpriseForbiddenException("无菜单权限：" + permission);
        }
    }

    private SysMenu findMenuByPermission(String permission) {
        Map<Long, SysMenu> all = sysMenuDao.selectEffectiveAllMenuList(ConstantConfig.DEFAULT_PLATFORM);
        if (all == null || all.isEmpty()) {
            return null;
        }
        for (SysMenu menu : all.values()) {
            if (menu != null && Objects.equals(permission, menu.getPermission())) {
                return menu;
            }
        }
        return null;
    }
}
