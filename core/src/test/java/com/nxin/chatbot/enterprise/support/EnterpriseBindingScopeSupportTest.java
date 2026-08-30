package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * A-04：跨企业归属拒绝。
 */
@ExtendWith(MockitoExtension.class)
class EnterpriseBindingScopeSupportTest {

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private McpServerConfigDao mcpServerConfigDao;

    private EnterpriseBindingScopeSupport support;

    private final EnterpriseOrgContext org = new EnterpriseOrgContext(100L, 200L, null, null, null);

    @BeforeEach
    void setUp() {
        support = new EnterpriseBindingScopeSupport();
        ReflectionTestUtils.setField(support, "functionDetailDao", functionDetailDao);
        ReflectionTestUtils.setField(support, "mcpServerConfigDao", mcpServerConfigDao);
    }

    @Test
    void assertSkillOwned_rejectsOtherEnterprise() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(1L);
        detail.setEnterpriseId(999L);
        Mockito.when(functionDetailDao.selectByPrimaryKey(1L)).thenReturn(detail);

        Assertions.assertThrows(EnterpriseForbiddenException.class,
            () -> support.assertSkillOwned(1L, org));
    }

    @Test
    void assertSkillOwned_acceptsSameEnterprise() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(1L);
        detail.setEnterpriseId(100L);
        Mockito.when(functionDetailDao.selectByPrimaryKey(1L)).thenReturn(detail);

        Assertions.assertEquals(detail, support.assertSkillOwned(1L, org));
    }

    @Test
    void assertMcpReadable_allowsPlatformShared() {
        McpServerConfig config = new McpServerConfig();
        config.setId(9L);
        config.setEnterpriseId(McpConstants.PLATFORM_ENTERPRISE_ID);
        Mockito.when(mcpServerConfigDao.selectByPrimaryKey(9L)).thenReturn(config);

        Assertions.assertEquals(config, support.assertMcpReadable(9L, org));
    }

    @Test
    void assertMcpOwned_rejectsPlatformShared() {
        McpServerConfig config = new McpServerConfig();
        config.setId(9L);
        config.setEnterpriseId(McpConstants.PLATFORM_ENTERPRISE_ID);
        Mockito.when(mcpServerConfigDao.selectByPrimaryKey(9L)).thenReturn(config);

        Assertions.assertThrows(EnterpriseForbiddenException.class,
            () -> support.assertMcpOwned(9L, org));
    }
}
