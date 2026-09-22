package com.fip.chatbot.llm.service.channel.zxh.grpc.impl;


import com.fip.chatbot.common.redis.RedisCache;
import com.fip.chatbot.conversation.service.ChatMessageService;
import com.fip.chatbot.sensitiveWord.service.SensitiveWordService;
import com.fip.chatbot.llm.service.channel.zxh.grpc.ChatServiceGrpc;
import com.fip.chatbot.llm.service.channel.zxh.grpc.Reply;
import com.fip.chatbot.llm.service.channel.zxh.grpc.ZXHChatStreamResponse;
import com.fip.chatbot.llm.service.AsyncLLMService;
import com.fip.chatbot.llm.support.ReplyTimingIngressSupport;
import com.fip.chatbot.sse.service.SsePushService;
import io.grpc.stub.StreamObserver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ChatServiceImpl extends ChatServiceGrpc.ChatServiceImplBase {

    @Resource
    private RedisCache redisCache;
    @Resource
    private SsePushService ssePushService;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Resource
    private AsyncLLMService asyncLLMService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    /**
     * @param responseObserver responseObserver
     */
    @Override
    public StreamObserver<ZXHChatStreamResponse> processZXH2StreamCallbackV2(StreamObserver<Reply> responseObserver) {
        return new CumStreamObserver(redisCache, ssePushService, asyncLLMService, chatMessageService,
            sensitiveWordService, replyTimingIngressSupport, responseObserver);
    }

}
