package com.nxin.chatbot.aliyun.nls;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.nls.client.AccessToken;
import org.junit.jupiter.api.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.IOException;

/**

 *
 */
public class TokenTest {

    /**
     * AccessKey ID：***REMOVED_ALIBABA_KEY***
     * AccessKey Secret：***REMOVED_ALIBABA_SECRET***
     */
    @Test
    public void testOfMetabaseInfo() {
        String accessKeyId = "***REMOVED_ALIBABA_KEY***";
        String accessKeySecret = "***REMOVED_ALIBABA_SECRET***";

        System.out.println("accessKeyId="+accessKeyId+"; accessKeySecret="+accessKeySecret);
        AccessToken accessToken = new AccessToken(accessKeyId, accessKeySecret);
        try {
            accessToken.apply();
            System.out.println("Token: " + accessToken.getToken() + ", expire time: " + accessToken.getExpireTime());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
