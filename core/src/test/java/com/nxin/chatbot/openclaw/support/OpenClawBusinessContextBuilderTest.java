package com.nxin.chatbot.openclaw.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.openclaw.support.OpenClawBusinessContextBuilder;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class OpenClawBusinessContextBuilderTest {

    @Test
    void builds_context_and_run_env() {
        WebhookVo vo = new WebhookVo();
        vo.setEnterpriseId("634086739144001641");
        vo.setGroupId("957088881000000");
        vo.setBoId("1673225");
        vo.setMsgInput("{\"datasetToken\":\"tok\"}");

        JSONObject ctx = OpenClawBusinessContextBuilder.build(vo);
        assertEquals("1673225", ctx.getString("userId"));
        assertEquals("tok", ctx.getString("datasetToken"));

        JSONObject env = OpenClawBusinessContextBuilder.toRunEnv(vo);
        assertEquals("957088881000000", env.getString("groupId"));
        assertEquals("1673225", env.getString("userId"));
        assertFalse(env.containsKey("nested"));
    }
}
