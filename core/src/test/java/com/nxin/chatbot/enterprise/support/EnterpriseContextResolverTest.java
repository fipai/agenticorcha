package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.enterprise.bizenv.BizEnvSession;
import com.nxin.chatbot.enterprise.bizenv.BizEnvTokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * A-02：企业菜单只认 BizEnv Token，离散头不可用。
 */
@ExtendWith(MockitoExtension.class)
class EnterpriseContextResolverTest {

    @Mock
    private BizEnvTokenService bizEnvTokenService;

    @Mock
    private HttpServletRequest request;

    private EnterpriseContextResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new EnterpriseContextResolver();
        ReflectionTestUtils.setField(resolver, "bizEnvTokenService", bizEnvTokenService);
    }

    @Test
    void resolveRequired_rejectsDiscreteHeadersWithoutToken() {
        Mockito.when(request.getHeader(BizEnvTokenService.HEADER_BIZ_ENV_TOKEN)).thenReturn(null);

        Assertions.assertThrows(EnterpriseContextMissingException.class,
            () -> resolver.resolveRequired(request, null));
    }

    @Test
    void resolveRequired_acceptsValidBizEnvToken() {
        BizEnvSession session = new BizEnvSession();
        session.setEnterpriseId("100");
        session.setGroupId("200");
        Mockito.when(request.getHeader(BizEnvTokenService.HEADER_BIZ_ENV_TOKEN))
            .thenReturn("Bearer jwt-demo");
        Mockito.when(bizEnvTokenService.verifyToken("jwt-demo")).thenReturn(session);

        EnterpriseOrgContext ctx = resolver.resolveRequired(request, null);
        Assertions.assertEquals(100L, ctx.enterpriseId());
        Assertions.assertEquals(200L, ctx.groupId());
    }

    @Test
    void fromMap_readsFlatFields() {
        Map<String, Object> map = new HashMap<>();
        map.put("enterpriseId", "10001");
        map.put("groupId", "20001");
        map.put("factoryId", "30001");
        map.put("systems", 1);

        var env = resolver.fromMap(map);
        Assertions.assertEquals("10001", env.getEnterpriseId());
        Assertions.assertEquals("20001", env.getGroupId());
        Assertions.assertEquals("30001", env.getFactoryId());
        Assertions.assertEquals(1, env.getSystems());
    }

    @Test
    void fromMap_readsNestedBizEnvFields() {
        Map<String, Object> map = new HashMap<>();
        Map<String, Object> bizEnv = new HashMap<>();
        bizEnv.put("enterpriseId", "11001");
        bizEnv.put("groupId", "22001");
        bizEnv.put("factoryId", "33001");
        bizEnv.put("systems", "2");
        map.put("bizEnv", bizEnv);

        var env = resolver.fromMap(map);
        Assertions.assertEquals("11001", env.getEnterpriseId());
        Assertions.assertEquals("22001", env.getGroupId());
        Assertions.assertEquals("33001", env.getFactoryId());
        Assertions.assertEquals(2, env.getSystems());
    }
}
