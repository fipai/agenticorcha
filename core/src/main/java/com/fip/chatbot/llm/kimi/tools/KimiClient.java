package com.nxin.chatbot.llm.kimi.tools;

import cn.hutool.http.Header;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.Method;
import com.alibaba.fastjson2.JSONObject;
import com.google.gson.Gson;
import com.nxin.common.utils.OkHttpUtil;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import lombok.Data;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

@Data
@Slf4j
public class KimiClient {
    private static final String DEFAULT_BASE_URL = "https://api.moonshot.cn/v1";

    private static final String CHAT_COMPLETION_SUFFIX = "/chat/completions";
    private static final String MODELS_SUFFIX = "/models";
    private static final String FILES_SUFFIX = "/files";

    private String baseUrl;
    private String apiKey;

    public KimiClient(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL);
    }

    public KimiClient(String apiKey, String baseUrl) {
        this.apiKey = apiKey;
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        this.baseUrl = baseUrl;
    }

    public String getChatCompletionUrl() {
        return baseUrl + CHAT_COMPLETION_SUFFIX;
    }

    public String getModelsUrl() {
        return baseUrl + MODELS_SUFFIX;
    }

    public String getFilesUrl() {
        return baseUrl + FILES_SUFFIX;
    }

    public ModelsList ListModels() throws IOException {
        okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(getModelsUrl())
                .addHeader("Authorization", "Bearer " + getApiKey())
                .build();
        try {
            okhttp3.Response response = client.newCall(request).execute();
            String body = response.body().string();
            Gson gson = new Gson();
            return gson.fromJson(body, ModelsList.class);
        } catch (java.io.IOException e) {
            log.error("【kimi】获取模型列表异常：{}", e.getMessage());
            throw e;
        }
    }

    public String uploadFile(@NonNull File file) {
        return getCommonRequest(DEFAULT_BASE_URL + FILES_SUFFIX, apiKey)
                .method(Method.POST)
                .header("purpose", "file-extract")
                .form("file", file)
                .execute()
                .body();
    }

    public String getFileList() {
        return getCommonRequest(DEFAULT_BASE_URL + FILES_SUFFIX, apiKey)
                .execute()
                .body();
    }

    /**
     * 错误：{"error":{"message":"The requested resource was not found","type":"resource_not_found_error"}}
     * 正确：{"deleted":true,"id":"cpoktrqlnl9dc717hmrg","object":"file"}
     *
     * @param fileId fileId
     * @return String
     */
    public String deleteFile(@NonNull String fileId) {
        String res = getCommonRequest(DEFAULT_BASE_URL + FILES_SUFFIX + "/" + fileId, apiKey)
                .method(Method.DELETE)
                .execute()
                .body();
        if (null != res) {
            //错误：{"error":{"message":"The requested resource was not found","type":"resource_not_found_error"}}
            JSONObject r = JSONObject.parseObject(res);
            if (r.containsKey("error")) {
                log.error("【kimi】删除文件错误：{}", res);
                return null;
            }
            log.info("【kimi】文件删除：{}", res);
            return res;
        }
        return null;

    }

    public String getFileDetail(@NonNull String fileId) {
        return getCommonRequest(DEFAULT_BASE_URL + FILES_SUFFIX + "/" + fileId, apiKey)
                .execute()
                .body();
    }

    public String getFileContent(@NonNull String fileId) {
        String res = getCommonRequest(DEFAULT_BASE_URL + FILES_SUFFIX + "/" + fileId + "/content", apiKey)
                .execute()
                .body();
        if (null != res) {
            //错误：{"error":{"message":"The requested resource was not found","type":"resource_not_found_error"}}
            JSONObject r = JSONObject.parseObject(res);
            if (r.containsKey("error")) {
                log.error("【kimi】获取文件内容错误：{}", res);
                return null;
            }
            return res;
        }
        return null;
    }


    /**
     * @param request 会话参数
     * @return ChatCompletionResponse
     * @throws IOException IOException
     */
    public ChatCompletionResponse chatCompletion(ChatCompletionRequest request) throws IOException {
        request.stream = false;
        OkHttpClient client = OkHttpUtil.getInstance();
        MediaType mediaType = okhttp3.MediaType.parse("application/json");
        RequestBody body = okhttp3.RequestBody.create(new Gson().toJson(request), mediaType);
        Request httpRequest = new okhttp3.Request.Builder()
                .url(getChatCompletionUrl())
                .addHeader("Authorization", "Bearer " + getApiKey())
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build();
        try {
            Response response = client.newCall(httpRequest).execute();
            String responseBody = response.body().string();
            log.debug("【kimi】chatCompletion responseBody: {}", responseBody);
            Gson gson = new Gson();
            return gson.fromJson(responseBody, ChatCompletionResponse.class);
        } catch (java.io.IOException e) {
            log.error("【kimi】整体请求返回异常");
            throw e;
        }
    }

    /**
     * 核心：
     * return a stream of ChatCompletionStreamResponse
     */
    public Flowable<ChatCompletionStreamResponse> chatCompletionStream(ChatCompletionRequest request) throws IOException {
        request.stream = true;
        OkHttpClient client = OkHttpUtil.getInstance();
        MediaType mediaType = okhttp3.MediaType.parse("application/json");
        RequestBody body = okhttp3.RequestBody.create(new Gson().toJson(request), mediaType);
        Request httpRequest = new okhttp3.Request.Builder()
                .url(getChatCompletionUrl())
                .addHeader("Authorization", "Bearer " + getApiKey())
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build();
        Response response = client.newCall(httpRequest).execute();
        if (response.code() != 200) {
            throw new RuntimeException("Failed to start stream: " + response.body());
        }

        // get response body line by line
        return Flowable.create(emitter -> {
            okhttp3.ResponseBody responseBody = response.body();
            if (responseBody == null) {
                emitter.onError(new RuntimeException("Response body is null"));
                return;
            }
            String line;
            while ((line = responseBody.source().readUtf8Line()) != null) {
                if (line.startsWith("data:")) {
                    line = line.substring(5);
                    line = line.trim();
                }
                if (Objects.equals(line, "[DONE]")) {
                    emitter.onComplete();
                    return;
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                ChatCompletionStreamResponse streamResponse = JSONObject.parseObject(line, ChatCompletionStreamResponse.class);
                emitter.onNext(streamResponse);
            }
            emitter.onComplete();
        }, BackpressureStrategy.BUFFER);
    }


    private static HttpRequest getCommonRequest(@NonNull String url, String apiKey) {
        return HttpRequest.of(url).header(Header.AUTHORIZATION, "Bearer " + apiKey);
    }
}
