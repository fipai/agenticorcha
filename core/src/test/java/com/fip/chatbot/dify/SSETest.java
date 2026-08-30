package com.nxin.chatbot.dify;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.dify.vo.MessageDify;
import io.reactivex.rxjava3.annotations.Nullable;
import okhttp3.*;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.runner.RunWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import java.util.HashMap;
import java.util.concurrent.TimeUnit;
/**
 * 服务端接受SSE 测试
 *
 * @author slj
 * @date 2024/05/11 10:44
 **/
@SpringBootTest
@RunWith(SpringRunner.class)
public class SSETest {
    public static Logger log = LoggerFactory.getLogger(SSETest.class);
    /**
     * 请求体
     * {
     *     "inputs": {
     *     },
     *     "query": "查询广东省生猪价格?",
     *     "response_mode": "streaming",
     *     "conversation_id": "",
     *     "user": "abc-123",
     *     "files": [
     *     ]
     * }
     */
    @Test
    public void getSSEEventSource(){
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(50, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.MINUTES)
                .build();

        EventSource.Factory factory = EventSources.createFactory(client);

        MessageDify messageDify = new MessageDify();

        HashMap<String, Object> map = new HashMap<>();
        JSONObject inputs = new JSONObject();
        inputs.put("userId","1673225");
        inputs.put("groupId","2379608");
        inputs.put("pigFarmId","2103231752110001077");
        messageDify.setInputs(inputs);
        messageDify.setQuery("查询广东省生猪价格?");
        messageDify.setResponse_mode("streaming");
        messageDify.setConversation_id("1673225");
        messageDify.setUser("1673225");
//        messageDify.setFiles(new ArrayList<File>().add(new File()));
        String json = JSON.toJSONString(messageDify);
        RequestBody body = RequestBody.create(MediaType.parse("application/json; charset=utf-8"),json);
        // 请求对象
        Request request = new Request.Builder()
                .addHeader("Authorization", "Bearer app-DmviuaHsxATbt4M7Z8FUvwkR")
                .url("https://aidi.t.nxin.com/v1/chat-messages")
                .post(body)
                .build();


        // 自定义监听器
        EventSourceListener eventSourceListener = new EventSourceListener() {
            @Override
            public void onOpen(@NotNull EventSource eventSource, @NotNull Response response) {
                super.onOpen(eventSource, response);
                log.info("onOpen---->{}",eventSource.toString());
            }

            @Override
            public void onEvent(@NotNull EventSource eventSource, @Nullable String id, @Nullable String type, @NotNull String data) {
                //   接受消息 data
                super.onEvent(eventSource, id, type, data);
                log.info("onEvent---->eventSource:{},id:{},type:{},data：{}",eventSource,id,type,data);
            }

            @Override
            public void onClosed(@NotNull EventSource eventSource) {
                super.onClosed(eventSource);
            }

            @Override
            public void onFailure(@NotNull EventSource eventSource, @Nullable Throwable t, @Nullable Response response) {
                super.onFailure(eventSource, t, response);
            }
        };

        // 创建事件
        EventSource eventSource = factory.newEventSource(request, eventSourceListener);

    }
}
