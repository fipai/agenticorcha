package com.nxin.chatbot.dify.service.impl;

import cn.hutool.http.ContentType;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.dify.listener.DifySSEListener;
import com.nxin.chatbot.dify.service.DifyService;
import com.nxin.chatbot.dify.vo.File;
import com.nxin.chatbot.dify.vo.MessageDify;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpUtil;
import io.reactivex.rxjava3.annotations.Nullable;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

/**
 * dify 服务
 */
@Slf4j
@Service
public class DifyServiceImpl implements DifyService {
    @Resource
    private AsyncLLMService asyncLLMService;
    @Resource
    private RedisCache redisCache;

    /**
     * dify-核心对话
     *
     * @param webhookVo   webhookVo
     * @param messageDify messageDify
     * @param botChannel  botChannel
     * @return SysResult
     */
    @Override
    @Async("asyncServiceExecutor")
    public void asyncChatMessage(WebhookVo webhookVo, MessageDify messageDify, BotChannel botChannel, DigitalHuman digitalHuman) {
        log.info("【Dify模型调用】:时间【{}】：通道名：{},conversion_id：{}, digitalHumanAppKey:{}", webhookVo.getTs(), botChannel.getName(), messageDify.getConversation_id(), digitalHuman.getAppKey());
        EventSource.Factory factory = EventSources.createFactory(OkHttpUtil.getInstance());
        String json = JSONObject.toJSONString(messageDify);
//        RequestBody body = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), json);
        RequestBody body = RequestBody.create(json, MediaType.get(ContentType.JSON.getValue()));
        // 请求对象
        Request request = new Request.Builder()
                .addHeader("ContentType", "application/json")
                .header("Accept", "*/*")
                .addHeader("Connection", "keep-alive")
                .addHeader("Authorization", digitalHuman.getAppKey())
                .url(botChannel.getHost() + botChannel.getPath())
//                .url("http://10.100.25.53:80/v1/chat-messages")
                .post(body)
                .build();

        // 自定义监听器
        DifySSEListener eventSourceListener = new DifySSEListener(webhookVo, messageDify, asyncLLMService, redisCache);
        // 创建事件
        factory.newEventSource(request, eventSourceListener);
        try {
            // 等待 EventSourceListener 监听处理结束
            eventSourceListener.getCountDownLatch().await();
        } catch (InterruptedException e) {
            //TODO 回调补充
            log.error("dify 异常：{}", e.getMessage());
        }
        log.info("【Dify会话结束】 conversation_id={}", messageDify.getConversation_id());
    }

    /**
     * dify-对话--测试
     *
     * @param messageDify messageDify
     * @return SysResult
     */
    @Override
    public SysResult<?> chatMessage(MessageDify messageDify) throws InterruptedException {
        EventSource.Factory factory = EventSources.createFactory(OkHttpUtil.getInstance());
        JSONObject inputs = new JSONObject();
        inputs.put("userId", "1673225");
        inputs.put("groupId", "2379608");
        inputs.put("pigFarmId", "2103231752110001077");
        messageDify.setInputs(inputs);
        messageDify.setQuery("查询广东省生猪价格?");
        messageDify.setResponse_mode("streaming");
        messageDify.setConversation_id("d1212de9-2592-47ac-a45c-1f174b1fa349");
        messageDify.setUser("1673225");
        ArrayList<File> filesArray = new ArrayList<>();
        filesArray.add(new File());
        messageDify.setFiles(filesArray);
        String json = JSONObject.toJSONString(messageDify);
//        json = JSONObject.toJSONString(MESSAGE_DIFY);
        RequestBody body = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), json);


        // 请求对象
        Request request = new Request.Builder()
                .addHeader("ContentType", "application/json")
                .header("Accept", "*/*")
                .addHeader("Connection", "keep-alive")
                .addHeader("Authorization", "Bearer app-DmviuaHsxATbt4M7Z8FUvwkR")
                .url("https://aidi.t.nxin.com/v1/chat-messages")
//                .url("http://10.100.25.53:80/v1/chat-messages")
                .post(body)
                .build();

        getAsyncSSE(messageDify);
        log.info("请求结束");
        return SysResult.success();
    }

    public static void getAsyncSSE(MessageDify messageDify) {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(50, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.MINUTES)
                .build();

        EventSource.Factory factory = EventSources.createFactory(client);
        // 请求体
        String json = JSONObject.toJSONString(messageDify);
        RequestBody body = RequestBody.create(MediaType.parse("application/json"), json);
        // 请求对象
        Request request = new Request.Builder()
                .addHeader("ContentType", "application/json")
                .header("Accept", "*/*")
                .addHeader("Connection", "keep-alive")
                .addHeader("Authorization", "Bearer app-DmviuaHsxATbt4M7Z8FUvwkR")
                .url("https://aidi.t.nxin.com/v1/chat-messages")
//                .url("http://10.100.25.53:80/v1/chat-messages")
                .post(body)
                .build();

        // 自定义监听器
        EventSourceListener eventSourceListener = new EventSourceListener() {
            @Override
            public void onOpen(EventSource eventSource, Response response) {
                super.onOpen(eventSource, response);
                log.info("onOpen------------------>response={}", response);
            }

            @Override
            public void onEvent(EventSource eventSource, @Nullable String id, @Nullable String type, String data) {
                //   接受消息 data
                super.onEvent(eventSource, id, type, data);
                log.info("onEvent------------------>data={}", data);
            }

            @Override
            public void onClosed(EventSource eventSource) {
                super.onClosed(eventSource);
            }

            @Override
            public void onFailure(EventSource eventSource, @Nullable Throwable t, @Nullable Response response) {
                super.onFailure(eventSource, t, response);
                log.info("onFailure------------------>response={}", response);
            }
        };

        // 创建事件
        factory.newEventSource(request, eventSourceListener);

    }
}
