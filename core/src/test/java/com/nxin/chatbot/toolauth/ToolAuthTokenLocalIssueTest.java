package com.nxin.chatbot.toolauth;

import com.nxin.chatbot.ChatServiceApplication;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolauth.service.ToolAuthTokenService;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 本地签发可用的 X-Tool-Token：IDE 右键跑 {@link #issueLocalToken()} 即可。
 * <p>
 * 依赖本机 Apollo（{@code chatbot.tool.auth.secret}）与 Redis，与线上验签路径一致。
 */
@SpringBootTest(classes = ChatServiceApplication.class)
class ToolAuthTokenLocalIssueTest {

    @Resource
    private ToolAuthTokenService toolAuthTokenService;
    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @Test
    void issueLocalToken() {
        Assumptions.assumeTrue(StringUtils.isNotBlank(toolGatewayProperties.getAuthSecret()),
                "未配置 chatbot.tool.auth.secret，跳过本地签发");

        // 按需改上下文；userId 对应 session.userId / JWT sub
        ToolAuthSession session = new ToolAuthSession();
        session.setEnterpriseId(null);
        session.setGroupId(null);
        session.setHumanId(null);
        session.setActor("local-test");

        String userId = "1001";
        String token = toolAuthTokenService.createToken(userId, session);
        Assertions.assertNotNull(toolAuthTokenService.verifyToken(token), "签发后应能验签通过");

        System.out.println("X-Tool-Token: Bearer " + token);
        System.out.println("expireAt=" + session.getExpireAt());
        System.out.println("sid=" + session.getSid());
    }
}
