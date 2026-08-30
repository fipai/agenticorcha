package com.nxin.chatbot.kimi.tools;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import com.nxin.chatbot.llm.kimi.service.impl.KimiServiceImpl;
import com.nxin.chatbot.llm.kimi.tools.*;
import org.junit.jupiter.api.Test;

import java.util.List;


public class ApiTest {

    @Test
    void getModelList() {
        System.out.println(MoonshotAiUtils.getModelList());
    }

    @Test
    void uploadFile() {
        System.out.println(MoonshotAiUtils.uploadFile(FileUtil.file("E:\\github\\MoonshotAI-Cookbook\\examples\\java_sdk\\doc\\售前知识库问题清单.docx")));
    }

    @Test
    void getFileList() {
        System.out.println(MoonshotAiUtils.getFileList());
    }

    @Test
    void deleteFile() {
        System.out.println(MoonshotAiUtils.deleteFile("cpoktrqlnl9dc717hmrg"));
        // 错误：{"error":{"message":"The requested resource was not found","type":"resource_not_found_error"}}
        // 正确：{"deleted":true,"id":"cpoktrqlnl9dc717hmrg","object":"file"}
        System.out.println(MoonshotAiUtils.getFileList());
    }

    @Test
    void getFileContent() {
        System.out.println(MoonshotAiUtils.getFileContent("cplq79ucp7f3ocdtfpgg1"));
    }

    @Test
    void getFileDetail() {
        System.out.println(MoonshotAiUtils.getFileDetail("cplq79ucp7f3ocdtfpgg"));
    }

    @Test
    void estimateTokenCount() {
        List<Message> messages = CollUtil.newArrayList(
                new Message(RoleEnum.system.name(), "你是kimi AI"),
                new Message(RoleEnum.user.name(), "hello")
        );
        System.out.println(MoonshotAiUtils.estimateTokenCount("moonshot-v1-8k", messages));
    }

    @Test
    void chat(){
        List<Message> messages = CollUtil.newArrayList(
                new Message(RoleEnum.system.name(), "你是kimi AI"),
                new Message(RoleEnum.user.name(), "hello")
        );
        MoonshotAiUtils.chat("moonshot-v1-8k",messages);
    }
    @Test
    void chatStream() {
        List<ChatCompletionMessage> messages = CollUtil.newArrayList(
                new ChatCompletionMessage(RoleEnum.system.name(), "你是kimi AI"),
                new ChatCompletionMessage(RoleEnum.user.name(), "hello")
        );
        ChatCompletionRequest messageRequest = new ChatCompletionRequest(
                "moonshot-v1-32k",
                messages,
                1000,
                0.3f,
                1
        );
        KimiServiceImpl.getAsyncStream(messageRequest);
    }

    @Test
    void chatCompletion() {
        List<ChatCompletionMessage> messages = CollUtil.newArrayList(
                new ChatCompletionMessage(RoleEnum.system.name(), "你是kimi AI"),
                new ChatCompletionMessage(RoleEnum.user.name(), "hello")
        );
        ChatCompletionRequest messageRequest = new ChatCompletionRequest(
                "moonshot-v1-8k",
                messages,
                1000,
                0.3f,
                1
        );
        ChatCompletionResponse res = KimiServiceImpl.chatCompletion(messageRequest);
    }

}
