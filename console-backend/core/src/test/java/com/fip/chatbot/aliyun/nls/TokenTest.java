package com.fip.chatbot.aliyun.nls;

import com.alibaba.nls.client.AccessToken;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * 阿里云 NLS 取 token 的手工冒烟测试：需要真实 AccessKey，没配就跳过。
 *
 * <pre>
 * ALIBABA_NLS_ACCESS_KEY_ID=xxx ALIBABA_NLS_ACCESS_KEY_SECRET=yyy \
 *   ./gradlew --offline :core:test --tests '*TokenTest'
 * </pre>
 */
public class TokenTest {

    @Test
    public void testOfMetabaseInfo() throws IOException {
        String accessKeyId = System.getenv("ALIBABA_NLS_ACCESS_KEY_ID");
        String accessKeySecret = System.getenv("ALIBABA_NLS_ACCESS_KEY_SECRET");
        Assumptions.assumeTrue(
                accessKeyId != null && !accessKeyId.isBlank()
                        && accessKeySecret != null && !accessKeySecret.isBlank(),
                "未设置 ALIBABA_NLS_ACCESS_KEY_ID / ALIBABA_NLS_ACCESS_KEY_SECRET，跳过");

        AccessToken accessToken = new AccessToken(accessKeyId, accessKeySecret);
        accessToken.apply();
        // 凭据无效时 apply() 不抛异常，只是把 token 留成 null、expireTime 留成 0。
        Assertions.assertNotNull(accessToken.getToken(), "取 token 失败");
        Assertions.assertTrue(accessToken.getExpireTime() > 0, "expireTime 应大于 0");
    }
}
