package com.nxin.chatbot.channel.znt;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.channel.znt.config.ZntChannelProperties;
import com.nxin.chatbot.channel.znt.controller.ZntChannelPushController;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushResult;
import com.nxin.chatbot.channel.znt.service.ZntChannelPushService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ZntChannelPushControllerTest {

    private static final String TOKEN = "dev-znt-push-token";

    private MockMvc mockMvc;

    @Mock
    private ZntChannelPushService zntChannelPushService;

    @Mock
    private ZntChannelProperties zntChannelProperties;

    @InjectMocks
    private ZntChannelPushController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        ZntChannelProperties.Push push = new ZntChannelProperties.Push();
        push.setToken(TOKEN);
        when(zntChannelProperties.getPush()).thenReturn(push);
    }

    @Test
    void pushProactive_portalPath_requiresBearer() throws Exception {
        mockMvc.perform(
                        post("/api/portal/channel/znt/v1/push/proactive")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"receiverUserId\":\"1787161\",\"title\":\"t\",\"content\":\"<p>x</p>\"}")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(-1));

        verify(zntChannelPushService, never()).pushProactive(any());
    }

    @Test
    void pushProactive_portalPath_success() throws Exception {
        when(zntChannelPushService.pushProactive(any())).thenReturn(
                ZntProactivePushResult.builder()
                        .pushKey("dh-test:1787161")
                        .humanCode("dh-test")
                        .accountId(739L)
                        .receiverUserId("1787161")
                        .dedupeSkipped(false)
                        .build()
        );

        mockMvc.perform(
                        post("/api/portal/channel/znt/v1/push/proactive")
                                .header("Authorization", "Bearer " + TOKEN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"receiverUserId\":\"1787161\",\"title\":\"t\",\"content\":\"<p>x</p>\"}")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.accountId").value(739));

        verify(zntChannelPushService).pushProactive(any(ZntProactivePushRequest.class));
    }

    void pushProactive_channelPath_success() throws Exception {
        when(zntChannelPushService.pushProactive(any())).thenReturn(
                ZntProactivePushResult.builder()
                        .pushKey("dh-test:1787161")
                        .humanCode("dh-test")
                        .accountId(739L)
                        .receiverUserId("1787161")
                        .dedupeSkipped(false)
                        .build()
        );

        mockMvc.perform(
                        post("/api/channel/znt/v1/push/proactive")
                                .header("Authorization", "Bearer " + TOKEN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"receiverUserId\":\"1787161\",\"title\":\"t\",\"content\":\"<p>x</p>\"}")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(zntChannelPushService).pushProactive(any(ZntProactivePushRequest.class));
    }

    @Test
    void pushProactive_mapsNoAccountIdToFail() throws Exception {
        when(zntChannelPushService.pushProactive(any()))
                .thenThrow(new IllegalStateException("digital human has no bound official account"));

        String body = mockMvc.perform(
                        post("/api/channel/znt/v1/push/proactive")
                                .header("Authorization", "Bearer " + TOKEN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"receiverUserId\":\"1787161\"}")
                )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JSONObject json = JSON.parseObject(body);
        assertEquals(-1, json.getIntValue("code"));
        assertTrue(json.getString("msg").contains("no bound official account"));
    }
}
