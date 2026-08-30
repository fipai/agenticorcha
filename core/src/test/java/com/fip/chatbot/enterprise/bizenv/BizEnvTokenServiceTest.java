package com.nxin.chatbot.enterprise.bizenv;

import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * BizEnv Token 签发/验签闭环（不启 Spring Boot；内存模拟 Redis）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BizEnvTokenServiceTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private final Map<String, String> redis = new HashMap<>();
    private BizEnvTokenService service;

    @BeforeEach
    void setUp() {
        ToolGatewayProperties props = new ToolGatewayProperties();
        props.getAuth().setSecret("unit-test-biz-env-secret");

        Mockito.when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        Mockito.doAnswer(inv -> {
            redis.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOperations).set(ArgumentMatchers.anyString(), ArgumentMatchers.anyString(),
            ArgumentMatchers.anyLong(), ArgumentMatchers.any(TimeUnit.class));
        Mockito.when(valueOperations.get(ArgumentMatchers.anyString()))
            .thenAnswer(inv -> redis.get(inv.getArgument(0)));

        service = new BizEnvTokenService();
        ReflectionTestUtils.setField(service, "toolGatewayProperties", props);
        ReflectionTestUtils.setField(service, "stringRedisTemplate", stringRedisTemplate);
    }

    @Test
    void createAndVerify_roundTrip() {
        BizEnvSession session = new BizEnvSession();
        session.setEnterpriseId("634086739144001641");
        session.setGroupId("957088881000000");
        session.setFactoryId("10001");
        session.setSystems(1);

        String token = service.createToken("1787161", session);
        Assertions.assertTrue(token != null && !token.isBlank());
        Assertions.assertEquals("1787161", session.getUserId());
        Assertions.assertNotNull(session.getSid());

        BizEnvSession verified = service.verifyToken(token);
        Assertions.assertNotNull(verified);
        Assertions.assertEquals("634086739144001641", verified.getEnterpriseId());
        Assertions.assertEquals("957088881000000", verified.getGroupId());
        Assertions.assertEquals("10001", verified.getFactoryId());
        Assertions.assertEquals(1, verified.getSystems());
        Assertions.assertEquals("1787161", verified.getUserId());
    }

    @Test
    void create_requiresGroupAndEnterprise() {
        BizEnvSession session = new BizEnvSession();
        session.setEnterpriseId("1");
        Assertions.assertThrows(IllegalArgumentException.class,
            () -> service.createToken("1", session));
    }

    @Test
    void verify_rejectsTamperedToken() {
        BizEnvSession session = new BizEnvSession();
        session.setEnterpriseId("1");
        session.setGroupId("2");
        String token = service.createToken("9", session);
        Assertions.assertNull(service.verifyToken(token + "x"));
        Assertions.assertNull(service.verifyToken(null));
    }
}
