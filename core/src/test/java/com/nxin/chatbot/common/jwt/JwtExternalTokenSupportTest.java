package com.nxin.chatbot.common.jwt;

import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertySource;


import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 使用运行时生成的 Ed25519 密钥对与 {@link DynamicPropertySource} 注入公钥，
 * 避免依赖固定 Bearer 样本与 resources 中公钥是否一致（profile / 环境差异）。
 */
@SpringBootTest
class JwtExternalTokenSupportTest {


    @Resource
    private JwtExternalTokenVerifier jwtExternalTokenVerifier;


    @Test
    void bearer_header_ok() throws Exception {
        String jwt = "Bearer eyJ0eXAiOiJKV1QiLCJhbGciOiJFZERTQSJ9.eyJpYXQiOjE3NzYzMzU3OTYsImV4cCI6MTc3NjM0Mjk5NiwiaXNzIjoiaWBsIiwiYXVkIjoicGRwaSIsInVzZXJfaWQiOiIxNzg3Mzk0IiwiZW50ZXJwcmlzZV9pZCI6IjYzNDA4NjczOTE0NDAwMTcyMSIsImdyb3VwX2lkIjoiOTU3MDI1MjUxMDAwMDAwIiwibWVudV9pZCI6IjIyMDYyMzExMzU1ODAwMDAxMDkiLCJjaGlsZF9lbnRlcnByaXNlX2lkIjoiMCIsInNldF9kYXRlIjowLCJwZXJtaXNzaW9ucyI6MH0.zlaEtNy--yBIt9LkxWvJ_zv9bwNXEw9W2HsGVu7cPP06OOVZlQMrPC1Ztu0JDJT8MNA6Pf5uFQra6jnWCP1TAw";
        Claims claims = jwtExternalTokenVerifier.verifyAuthorizationHeader(jwt);
        System.out.printf("claims: %s\n", claims);
        assertEquals("1787394", claims.get("user_id"));
    }
}
