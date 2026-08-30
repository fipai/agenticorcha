package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.system.dao.SysMenuDao;
import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

/**
 * A-06：aisi 权限码；未绑 qlw 时菜单存在即放行。
 */
@ExtendWith(MockitoExtension.class)
class EnterpriseMenuPermissionSupportTest {

    @Mock
    private SysMenuDao sysMenuDao;
    @Mock
    private QlwApiService qlwApiService;

    private EnterpriseMenuPermissionSupport support;

    private final EnterpriseOrgContext org = new EnterpriseOrgContext(100L, 200L, null, null, null);

    @BeforeEach
    void setUp() {
        support = new EnterpriseMenuPermissionSupport();
        ReflectionTestUtils.setField(support, "sysMenuDao", sysMenuDao);
        ReflectionTestUtils.setField(support, "qlwApiService", qlwApiService);
    }

    @Test
    void requirePermi_allowsWhenQlwMenuIdBlank() {
        SysMenu menu = new SysMenu();
        menu.setId(1);
        menu.setPermission(EnterpriseMenuPermissionSupport.PERM_SKILL);
        menu.setQlwMenuId("");
        Mockito.when(sysMenuDao.selectEffectiveAllMenuList(Mockito.any()))
            .thenReturn(Map.of(1L, menu));

        Assertions.assertDoesNotThrow(
            () -> support.requirePermi(88L, org, EnterpriseMenuPermissionSupport.PERM_SKILL));
        Mockito.verifyNoInteractions(qlwApiService);
    }

    @Test
    void requirePermi_rejectsMissingMenu() {
        Mockito.when(sysMenuDao.selectEffectiveAllMenuList(Mockito.any()))
            .thenReturn(Map.of());

        Assertions.assertThrows(EnterpriseForbiddenException.class,
            () -> support.requirePermi(88L, org, EnterpriseMenuPermissionSupport.PERM_MCP));
    }

    @Test
    void requirePermi_checksQlwWhenBound() {
        SysMenu menu = new SysMenu();
        menu.setId(2);
        menu.setPermission(EnterpriseMenuPermissionSupport.PERM_MCP);
        menu.setQlwMenuId("qlw-1");
        Mockito.when(sysMenuDao.selectEffectiveAllMenuList(Mockito.any()))
            .thenReturn(Map.of(2L, menu));
        QlwPermissionCheckResultVo vo = new QlwPermissionCheckResultVo();
        vo.setCDictCode("1");
        Mockito.when(qlwApiService.checkQlwPermissionList("88", "100", "qlw-1"))
            .thenReturn(Map.of("qlw-1", vo));

        Assertions.assertDoesNotThrow(
            () -> support.requirePermi(88L, org, EnterpriseMenuPermissionSupport.PERM_MCP));
    }
}
