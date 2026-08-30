package com.nxin.chatbot.llm.service.channel.zxh.grpc.impl;

import io.grpc.ServerBuilder;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * @author slj  2025-03-07
 * @description: GRPC服务启动监听
 */
@Component
public class GRPCtListener implements ApplicationListener<ApplicationReadyEvent> {
    private static final Logger logger= LoggerFactory.getLogger(GRPCtListener.class);

    @Resource
    private ChatServiceImpl chatServiceImpl;
    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        //初始redis API数据
        logger.info("GRPC start init begin");
        var server = ServerBuilder.forPort(8081).addService(chatServiceImpl).build();
        try {
            server.start();
            logger.info("GRPC Server started, listening on " + server.getPort());
        } catch (IOException e) {
            logger.warn("GRPC Server failed to start on port 8081 (HTTP/ZNT endpoints still available): {}", e.getMessage());
            return;
        }
//        try {
//            server.awaitTermination();
//        } catch (InterruptedException e) {
//            throw new RuntimeException(e);
//        }
        logger.info("GRPC start init end");
    }

}
