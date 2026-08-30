package com.nxin.chatbot.llm.service.channel.zxh.grpc.impl;


import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.llm.service.channel.zxh.grpc.ChatServiceGrpc;
import com.nxin.chatbot.llm.service.channel.zxh.grpc.Reply;
import com.nxin.chatbot.llm.service.channel.zxh.grpc.ZXHChatStreamResponse;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.sse.service.SsePushService;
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
