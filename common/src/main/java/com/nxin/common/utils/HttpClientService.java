package com.nxin.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.nxin.common.constants.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static com.nxin.common.constants.Constants.ENV;

/**
 * Java11+ HttpClient 工具类
 *
 * @author sunlingjun
 * @date 2021/12/09 13:09 v1
 * @date 2022/05/07 13:28 v2
 * @date 2023/06/07 17:28 v3
 **/
public class HttpClientService {
    private static final int LOG_MAX_LEN = 1024;
    private static final int DEFAULT_CORE_POOL_SIZE = 10;
    private static final int DEFAULT_MAX_POOL_SIZE = 400;
    private static final int DEFAULT_QUEUE_CAPACITY = 1024;
    private static final long DEFAULT_KEEP_ALIVE_MILLIS = 200L;
    private static final long REJECT_ALARM_INTERVAL_MILLIS = 60_000L;
    private static final Logger logger = LoggerFactory.getLogger(HttpClientService.class);
    private static final AtomicLong LAST_REJECT_ALARM_TS = new AtomicLong(0L);
    private static final ThreadFactory namedThreadFactory = new ThreadFactoryBuilder().setNameFormat("http-client-runner-%d").build();
    private static final int HTTP_CLIENT_CORE_POOL_SIZE = resolveInt("chatbot.http.client.pool.core-size", DEFAULT_CORE_POOL_SIZE, 1);
    private static final int HTTP_CLIENT_MAX_POOL_SIZE = Math.max(HTTP_CLIENT_CORE_POOL_SIZE,
        resolveInt("chatbot.http.client.pool.max-size", DEFAULT_MAX_POOL_SIZE, HTTP_CLIENT_CORE_POOL_SIZE));
    private static final int HTTP_CLIENT_QUEUE_CAPACITY = resolveInt("chatbot.http.client.pool.queue-capacity", DEFAULT_QUEUE_CAPACITY, 1);
    private static final long HTTP_CLIENT_KEEP_ALIVE_MILLIS = resolveLong("chatbot.http.client.pool.keepalive-millis",
        DEFAULT_KEEP_ALIVE_MILLIS, 0L);
    /**
     * 1、corePoolSize线程池的核心线程数
     * 2、maximumPoolSize能容纳的最大线程数
     * 3、keepAliveTime空闲线程存活时间
     * 4、unit 存活的时间单位
     * 5、workQueue 存放提交但未执行任务的队列
     * 6、threadFactory 创建线程的工厂类
     * 7、handler 等待队列满后的拒绝策略
     */
    private static final ExecutorService taskExe = new ThreadPoolExecutor(
        HTTP_CLIENT_CORE_POOL_SIZE,
        HTTP_CLIENT_MAX_POOL_SIZE,
        HTTP_CLIENT_KEEP_ALIVE_MILLIS,
        TimeUnit.MILLISECONDS,
        new LinkedBlockingQueue<>(HTTP_CLIENT_QUEUE_CAPACITY),
        namedThreadFactory,
        new AlertingCallerRunsPolicy()
    );
    public static HttpClient client = HttpClient.newBuilder()
            .sslContext(getSSLContext())
            .executor(taskExe).build();

    static {
        logger.info("HttpClientService thread pool initialized, coreSize={}, maxSize={}, queueCapacity={}, keepAliveMs={}",
            HTTP_CLIENT_CORE_POOL_SIZE, HTTP_CLIENT_MAX_POOL_SIZE, HTTP_CLIENT_QUEUE_CAPACITY, HTTP_CLIENT_KEEP_ALIVE_MILLIS);
    }

    /**
     * get请求
     *
     * @param url    请求地址
     * @param header 头参数
     * @return 结果
     */
    public static String doGet(String url, Map<String, String> header) {
        url = url.trim();
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).GET();
        buildHeader(header, builder);
        return executeSync(builder, getDefaultCharset());
    }

    /**
     * GET 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doGetPassThrough(String url, Map<String, String> header) {
        url = url.trim();
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).GET();
        buildHeader(header, builder);
        return executeSyncPassThrough(builder, getDefaultCharset());
    }

    /**
     * get请求
     *
     * @param url     请求地址
     * @param header  头参数
     * @param timeout 超时时长 秒
     * @return 结果
     */
    public static String doGet(String url, Map<String, String> header, long timeout) {
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(timeout)).GET();
        buildHeader(header, builder);
        return executeSync(builder, getDefaultCharset());
    }

    /**
     * post请求
     *
     * @param url    请求地址
     * @param header 头参数
     * @param body   body参数
     * @return 结果
     */
    public static String doPostJson(String url, Map<String, String> header, String body) {
        HttpJsonResult result = doPostJsonWithResult(url, header, body);
        return result.isSuccess() ? result.body() : null;
    }

    /**
     * POST JSON 并返回 HTTP 状态与响应体，便于调用方在失败时打结构化日志。
     */
    public static HttpJsonResult doPostJsonWithResult(String url, Map<String, String> header, String body) {
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        long st = System.currentTimeMillis();
        logger.info("doPostJson() start reqId:【{}】, url:【{}】,header:【{}】, body:【{}】,", st, url,
            previewHeaderForLog(header), previewBodyForLog(body));
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).POST(bodyPublisher);
        buildHeader(header, builder);
        HttpJsonResult result = executeSyncWithResult(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        if (result.isSuccess()) {
            logger.info("doPostJson() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】",
                st, url, et - st, result.statusCode());
        } else {
            logger.warn("doPostJson() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】, error:【{}】, body:【{}】,",
                st, url, et - st, result.statusCode(), result.errorMessage(),
                previewBodyForLog(result.body()));
        }
        return result;
    }

    /**
     * POST JSON 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doPostJsonPassThrough(String url, Map<String, String> header, String body) {
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        long st = System.currentTimeMillis();
        logger.info("doPostJsonPassThrough() start reqId:【{}】, url:【{}】,header:【{}】, body:【{}】,", st, url,
            previewHeaderForLog(header), previewBodyForLog(body));
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).POST(bodyPublisher);
        buildHeader(header, builder);
        HttpJsonResult result = executeSyncPassThrough(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doPostJsonPassThrough() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】,",
            st, url, et - st, result.statusCode());
        return result;
    }

    /**
     * put请求
     *
     * @param url    请求地址
     * @param header 头参数
     * @param body   body参数
     * @return 结果
     */
    public static String doPutJson(String url, Map<String, String> header, String body) {
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        long st = System.currentTimeMillis();
        logger.info("doPutJson() start reqId:【{}】, url:【{}】,header:【{}】, body:【{}】,", st, url,
            previewHeaderForLog(header), previewBodyForLog(body));
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).PUT(bodyPublisher);
        buildHeader(header, builder);
        String s = executeSync(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doPutJson() finished reqId:【{}】, url:【{}】,during:【{}】, result:【{}】,", st, url, et - st,
            previewBodyForLog(s));
        return s;
    }

    /**
     * PUT JSON 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doPutJsonPassThrough(String url, Map<String, String> header, String body) {
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        long st = System.currentTimeMillis();
        logger.info("doPutJsonPassThrough() start reqId:【{}】, url:【{}】,header:【{}】, body:【{}】,", st, url,
            previewHeaderForLog(header), previewBodyForLog(body));
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).PUT(bodyPublisher);
        buildHeader(header, builder);
        HttpJsonResult result = executeSyncPassThrough(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doPutJsonPassThrough() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】, result:【{}】,",
            st, url, et - st, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * PATCH JSON（透传任意 HTTP 状态；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false）。
     */
    public static HttpJsonResult doPatchJsonPassThrough(String url, Map<String, String> header, String body) {
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        long st = System.currentTimeMillis();
        logger.info("doPatchJsonPassThrough() start reqId:【{}】, url:【{}】,header:【{}】, body:【{}】,", st, url,
            previewHeaderForLog(header), previewBodyForLog(body));
        var builder = HttpRequest.newBuilder().uri(URI.create(url))
            .method("PATCH", bodyPublisher);
        buildHeader(header, builder);
        HttpJsonResult result = executeSyncPassThrough(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doPatchJsonPassThrough() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】, result:【{}】,",
            st, url, et - st, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * post请求
     *
     * @param url    请求地址
     * @param header 头参数
     * @param requestBody   body参数
     * @return 结果
     */
    public static String doDelete(String url, Map<String, String> header, String requestBody) {
        long st = System.currentTimeMillis();
        logger.info("doDelete() start reqId:【{}】, url:【{}】,header:【{}】", st, url, JSONObject.toJSONString(header));
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(url));
        buildHeader(header, builder);
        // 判断是否有请求体
        if (requestBody != null && !requestBody.isEmpty()) {
            builder.method("DELETE", HttpRequest.BodyPublishers.ofString(requestBody));
        } else {
            builder.DELETE();
        }
        String s = executeSync(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doDelete() finished reqId:【{}】, url:【{}】,during:【{}】, result:【{}】,", st, url, et - st,
            previewBodyForLog(s));
        return s;
    }

    /**
     * DELETE 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doDeletePassThrough(String url, Map<String, String> header, String requestBody) {
        long st = System.currentTimeMillis();
        logger.info("doDeletePassThrough() start reqId:【{}】, url:【{}】,header:【{}】", st, url,
            previewHeaderForLog(header));
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(url));
        buildHeader(header, builder);
        if (requestBody != null && !requestBody.isEmpty()) {
            builder.method("DELETE", HttpRequest.BodyPublishers.ofString(requestBody));
        } else {
            builder.DELETE();
        }
        HttpJsonResult result = executeSyncPassThrough(builder, getDefaultCharset());
        long et = System.currentTimeMillis();
        logger.info("doDeletePassThrough() finished reqId:【{}】, url:【{}】,during:【{}】, httpStatus:【{}】, result:【{}】,",
            st, url, et - st, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * post请求
     *
     * @param url     请求地址
     * @param header  头参数
     * @param body    body参数
     * @param timeout 超时时长 秒
     * @return 结果
     */
    public static String doPostJson(String url, Map<String, String> header, String body, long timeout) {
        logger.info("doPostJson()  url:[{}],header:[{}], body:[{}], timeout:[{}]", url,
            previewHeaderForLog(header), previewBodyForLog(body), timeout);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, getDefaultCharset());
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(timeout)).POST(bodyPublisher);
        buildHeader(header, builder);
        return executeSync(builder, getDefaultCharset());
    }

    /**
     * form表单
     *
     * @param url    请求地址
     * @param header 头参数
     * @param pd     post表单参数
     * @return 结果
     */
    public static String doPostForm(String url, Map<String, String> header, Map<String, String> pd, Charset charset) {
        return doPostForm(url, header, pd, charset, 0);
    }

    /**
     * form 表单 POST。
     *
     * @param timeoutSeconds 超时秒数；&lt;=0 表示不设置超时（沿用 HttpClient 默认）
     */
    public static String doPostForm(String url, Map<String, String> header, Map<String, String> pd, Charset charset,
                                    long timeoutSeconds) {
        long reqId = System.currentTimeMillis();
        logger.info("doPostForm() start url:【{}】, header【{}】， pd:【{}】, reqId:【{}】, timeoutSec:【{}】",
            url, previewHeaderForLog(header), previewFormParamsForLog(pd), reqId, timeoutSeconds);
        if (charset == null) {
            charset = getDefaultCharset();
        }
        String body = buildUrlEncodedFormBody(pd, charset);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, charset);
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(url)).POST(bodyPublisher);
        if (timeoutSeconds > 0) {
            builder.timeout(Duration.ofSeconds(timeoutSeconds));
        }
        buildHeader(header, builder);
        builder.setHeader("Content-Type", "application/x-www-form-urlencoded");
        String s = executeSync(builder, charset);
        long endTime = System.currentTimeMillis();
        logger.info("doPostForm() end url:【{}】,reqId:【{}】, 用时：【{}】ms, result:【{}】", url, reqId, endTime - reqId,
            previewBodyForLog(s));
        return s;
    }

    /**
     * POST form 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doPostFormPassThrough(String url, Map<String, String> header, Map<String, String> pd,
                                                       Charset charset) {
        long reqId = System.currentTimeMillis();
        if (charset == null) {
            charset = getDefaultCharset();
        }
        logger.info("doPostFormPassThrough() start url:【{}】, header【{}】， pd:【{}】, reqId:【{}】",
            url, previewHeaderForLog(header), previewFormParamsForLog(pd), reqId);
        String body = buildUrlEncodedFormBody(pd, charset);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, charset);
        HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(url)).POST(bodyPublisher);
        buildHeader(header, builder);
        builder.setHeader("Content-Type", "application/x-www-form-urlencoded");
        HttpJsonResult result = executeSyncPassThrough(builder, charset);
        long endTime = System.currentTimeMillis();
        logger.info("doPostFormPassThrough() end url:【{}】,reqId:【{}】, 用时：【{}】ms, httpStatus:【{}】, result:【{}】",
            url, reqId, endTime - reqId, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * form表单
     *
     * @param url    请求地址
     * @param header 头参数
     * @param pd     post表单参数
     * @return 结果
     */
    public static String doPutForm(String url, Map<String, String> header, Map<String, String> pd, Charset charset) {
        long reqId = System.currentTimeMillis();
        logger.info("doPutForm() start url:【{}】, header【{}】， pd:【{}】, reqId:【{}】", url, previewHeaderForLog(header),
            previewFormParamsForLog(pd), reqId);
        if (charset == null) {
            charset = getDefaultCharset();
        }
        String body = buildUrlEncodedFormBody(pd, charset);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, charset);
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).PUT(bodyPublisher);
        buildHeader(header, builder);
        builder.setHeader("Content-Type", "application/x-www-form-urlencoded");
        String s = executeSync(builder, charset);
        long endTime = System.currentTimeMillis();
        logger.info("doPutForm() end url:【{}】,reqId:【{}】, 用时：【{}】ms, result:【{}】", url, reqId, endTime - reqId,
            previewBodyForLog(s));
        return s;
    }

    /**
     * PUT form 透传：任意 HTTP 状态均返回 body；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false。
     */
    public static HttpJsonResult doPutFormPassThrough(String url, Map<String, String> header, Map<String, String> pd,
                                                      Charset charset) {
        long reqId = System.currentTimeMillis();
        if (charset == null) {
            charset = getDefaultCharset();
        }
        logger.info("doPutFormPassThrough() start url:【{}】, header【{}】， pd:【{}】, reqId:【{}】",
            url, previewHeaderForLog(header), previewFormParamsForLog(pd), reqId);
        String body = buildUrlEncodedFormBody(pd, charset);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, charset);
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).PUT(bodyPublisher);
        buildHeader(header, builder);
        builder.setHeader("Content-Type", "application/x-www-form-urlencoded");
        HttpJsonResult result = executeSyncPassThrough(builder, charset);
        long endTime = System.currentTimeMillis();
        logger.info("doPutFormPassThrough() end url:【{}】,reqId:【{}】, 用时：【{}】ms, httpStatus:【{}】, result:【{}】",
            url, reqId, endTime - reqId, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * PATCH form（透传任意 HTTP 状态；仅传输失败时 {@link HttpJsonResult#hasHttpResponse()} 为 false）。
     */
    public static HttpJsonResult doPatchFormPassThrough(String url, Map<String, String> header, Map<String, String> pd,
                                                        Charset charset) {
        long reqId = System.currentTimeMillis();
        if (charset == null) {
            charset = getDefaultCharset();
        }
        logger.info("doPatchFormPassThrough() start url:【{}】, header【{}】， pd:【{}】, reqId:【{}】",
            url, previewHeaderForLog(header), previewFormParamsForLog(pd), reqId);
        String body = buildUrlEncodedFormBody(pd, charset);
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.ofString(body, charset);
        var builder = HttpRequest.newBuilder().uri(URI.create(url)).method("PATCH", bodyPublisher);
        buildHeader(header, builder);
        builder.setHeader("Content-Type", "application/x-www-form-urlencoded");
        HttpJsonResult result = executeSyncPassThrough(builder, charset);
        long endTime = System.currentTimeMillis();
        logger.info("doPatchFormPassThrough() end url:【{}】,reqId:【{}】, 用时：【{}】ms, httpStatus:【{}】, result:【{}】",
            url, reqId, endTime - reqId, result.statusCode(), previewBodyForLog(result.body()));
        return result;
    }

    /**
     * form表单
     *
     * @param url    请求地址
     * @param header 头参数
     * @param pd     post表单参数
     * @return 结果
     */
    public static String doPostForm(String url, Map<String, String> header, Map<String, String> pd) {
      return doPostForm(url,header,pd,getDefaultCharset());
    }



    /**
     * form表单
     *
     * @param url    请求地址
     * @param header 头参数
     * @param pd     post表单参数
     * @return 结果
     */
    public static String doPutForm(String url, Map<String, String> header, Map<String, String> pd) {
        return doPutForm(url,header,pd,getDefaultCharset());
    }



    private static String executeAsync(HttpRequest.Builder builder, Charset charset) {
        var request = builder.build();
        try {

            CompletableFuture<String> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(HttpResponse::body);
            return response.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.error("executeAsync() interrupted", e);
            logger.error("[HttpClient 异步请求中断]异常信息：{}", e.getLocalizedMessage());
        } catch (Exception e) {
            logger.error("executeAsync() error", e);
            logger.error("[HttpClient 异步请求异常]异常信息：{}", e.getLocalizedMessage());
        }
        return null;
    }

    private static String executeSync(HttpRequest.Builder builder, Charset charset) {
        HttpJsonResult result = executeSyncWithResult(builder, charset);
        return result.isSuccess() ? result.body() : null;
    }

    private static HttpJsonResult executeSyncWithResult(HttpRequest.Builder builder, Charset charset) {
        return executeSyncWithResult(builder, charset, true);
    }

    /**
     * 网关透传：任意 HTTP 状态均带 body 返回且不告警；仅传输失败时 status=-1。
     */
    private static HttpJsonResult executeSyncPassThrough(HttpRequest.Builder builder, Charset charset) {
        return executeSyncWithResult(builder, charset, false);
    }

    /**
     * @param alarmOnHttpError true：非 200/201 记 error 并发告警（旧行为）；false：任意 HTTP 状态均视为已收到响应，不告警
     */
    private static HttpJsonResult executeSyncWithResult(HttpRequest.Builder builder, Charset charset,
                                                        boolean alarmOnHttpError) {
        var request = builder.build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(charset));
            int statusCode = response.statusCode();
            String responseBody = response.body();
            if (statusCode == Constants.HTTP_SUCCESS_STATUS || statusCode == 201) {
                logger.info("接口请求成功，url:[{}], httpStatus:[{}], response:[{}]", request.uri(), statusCode,
                    LogPreviewUtils.truncateForLog(responseBody, LOG_MAX_LEN));
                return new HttpJsonResult(statusCode, responseBody, null);
            }
            // 透传模式：204/2xx/4xx/5xx 均返回 body，供网关原样交给调用方
            if (!alarmOnHttpError) {
                logger.info("接口透传非成功状态，url:[{}], httpStatus:[{}], response:[{}]", request.uri(), statusCode,
                    LogPreviewUtils.truncateForLog(responseBody, LOG_MAX_LEN));
                return new HttpJsonResult(statusCode, responseBody, null);
            }
            logger.error("接口异常 status:{}，接口：{}，返回：{}", statusCode, request.uri(),
                LogPreviewUtils.truncateForLog(responseBody, LOG_MAX_LEN));
            String alarmContent = String.format("环境：[%s], 调用接口：%s 请求状态码异常,status：%s", ENV, request.uri(),
                statusCode);
            McAlarmUtils.sendAlarmOfSmsAndWeChat(alarmContent, Constants.ALARM_USER_PHONE_LIST, CommonUtils.getLocalIp());
            return new HttpJsonResult(statusCode, responseBody, "http status " + statusCode);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            String errorDetail = describeException(e);
            String alarmContent = String.format("环境：[%s], 调用接口：%s 发生异常,msg：%s", ENV, request.uri(), errorDetail);
            McAlarmUtils.sendAlarmOfSmsAndWeChat(alarmContent, Constants.ALARM_USER_PHONE_LIST, CommonUtils.getLocalIp());
            logger.error("[HttpClient请求中断] uri={}, detail={}", request.uri(), errorDetail, e);
            return new HttpJsonResult(HttpJsonResult.STATUS_NO_RESPONSE, null, errorDetail);
        } catch (Exception e) {
            String errorDetail = describeException(e);
            String alarmContent = String.format("环境：[%s], 调用接口：%s 发生异常,msg：%s", ENV, request.uri(), errorDetail);
            McAlarmUtils.sendAlarmOfSmsAndWeChat(alarmContent, Constants.ALARM_USER_PHONE_LIST, CommonUtils.getLocalIp());
            logger.error("[HttpClient请求异常] uri={}, detail={}", request.uri(), errorDetail, e);
            return new HttpJsonResult(HttpJsonResult.STATUS_NO_RESPONSE, null, errorDetail);
        }
    }

    private static String describeException(Exception e) {
        if (e == null) {
            return "unknown";
        }
        String message = e.getMessage();
        if (message != null && !message.isBlank()) {
            return e.getClass().getSimpleName() + ": " + message;
        }
        return e.getClass().getSimpleName();
    }

    private static Charset getDefaultCharset() {
        return StandardCharsets.UTF_8;
    }

    private static int resolveInt(String key, int defaultValue, int minValue) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < minValue) {
                logger.warn("Invalid system property {}={}, use default {}", key, value, defaultValue);
                return defaultValue;
            }
            return parsed;
        } catch (RuntimeException e) {
            logger.warn("Parse system property failed, key={}, value={}, use default {}", key, value, defaultValue, e);
            return defaultValue;
        }
    }

    private static long resolveLong(String key, long defaultValue, long minValue) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed < minValue) {
                logger.warn("Invalid system property {}={}, use default {}", key, value, defaultValue);
                return defaultValue;
            }
            return parsed;
        } catch (RuntimeException e) {
            logger.warn("Parse system property failed, key={}, value={}, use default {}", key, value, defaultValue, e);
            return defaultValue;
        }
    }

    private static class AlertingCallerRunsPolicy implements RejectedExecutionHandler {
        private final RejectedExecutionHandler delegate = new ThreadPoolExecutor.CallerRunsPolicy();

        @Override
        public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
            int queueSize = executor != null && executor.getQueue() != null ? executor.getQueue().size() : -1;
            logger.error("HttpClient thread pool rejected task, activeCount={}, poolSize={}, maxPoolSize={}, queueSize={}, queueRemaining={}, completedTaskCount={}",
                executor == null ? -1 : executor.getActiveCount(),
                executor == null ? -1 : executor.getPoolSize(),
                executor == null ? -1 : executor.getMaximumPoolSize(),
                queueSize,
                executor == null || executor.getQueue() == null ? -1 : executor.getQueue().remainingCapacity(),
                executor == null ? -1 : executor.getCompletedTaskCount());

            long now = System.currentTimeMillis();
            long last = LAST_REJECT_ALARM_TS.get();
            if (now - last >= REJECT_ALARM_INTERVAL_MILLIS && LAST_REJECT_ALARM_TS.compareAndSet(last, now)) {
                String alarmContent = String.format(
                    "环境：[%s], HttpClient线程池触发拒绝策略, poolSize=%s, active=%s, max=%s, queueSize=%s, queueRemaining=%s",
                    ENV,
                    executor == null ? -1 : executor.getPoolSize(),
                    executor == null ? -1 : executor.getActiveCount(),
                    executor == null ? -1 : executor.getMaximumPoolSize(),
                    queueSize,
                    executor == null || executor.getQueue() == null ? -1 : executor.getQueue().remainingCapacity());
                McAlarmUtils.sendAlarmOfSmsAndWeChat(alarmContent, Constants.ALARM_USER_PHONE_LIST, CommonUtils.getLocalIp());
            }
            delegate.rejectedExecution(r, executor);
        }
    }

    /** 日志预览：JSON 按字段截断字符串值，非 JSON 整段截断 */
    private static String previewBodyForLog(String body) {
        if (body == null || body.isBlank()) {
            return body;
        }
        String trimmed = body.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return LogPreviewUtils.truncateJsonStringValuesForLog(body, LOG_MAX_LEN);
        }
        return LogPreviewUtils.truncateForLog(body, LOG_MAX_LEN);
    }

    private static String previewHeaderForLog(Map<String, String> header) {
        if (header == null || header.isEmpty()) {
            return JSONObject.toJSONString(header);
        }
        return LogPreviewUtils.truncateForLog(JSONObject.toJSONString(header), LOG_MAX_LEN);
    }

    private static String previewFormParamsForLog(Map<String, String> pd) {
        if (pd == null || pd.isEmpty()) {
            return String.valueOf(pd);
        }
        return LogPreviewUtils.truncateForLog(String.valueOf(pd), LOG_MAX_LEN);
    }

    private static void buildHeader(Map<String, String> header, HttpRequest.Builder builder) {
        if (header != null && !header.isEmpty()) {
            for (Map.Entry<String, String> entry : header.entrySet()) {
                builder.setHeader(entry.getKey(), entry.getValue());
            }
        }
        builder.setHeader("Content-Type", "application/json");
    }

    /**
     * 构建 application/x-www-form-urlencoded 请求体；键值均 URL 编码，避免 HTML/XML 中的 {@code &} 截断参数。
     */
    private static String buildUrlEncodedFormBody(Map<String, String> pd, Charset charset) {
        StringBuilder sb = new StringBuilder();
        if (pd != null) {
            for (Map.Entry<String, String> entry : pd.entrySet()) {
                sb.append(URLEncoder.encode(entry.getKey(), charset));
                sb.append("=");
                String value = entry.getValue();
                sb.append(value == null ? "" : URLEncoder.encode(value, charset));
                sb.append("&");
            }
        }
        sb.append("tmp=tmp");
        return sb.toString();
    }

    /**
     * 针对某些https请求，忽略证书验证
     *
     * @return SSLContext
     */
    private static SSLContext getSSLContext() {

        SSLContext sslContext = null;
        try {
            sslContext = SSLContext.getInstance("TLS");
            X509TrustManager trustManager = new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                }

                public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                }

                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            sslContext.init(null, new TrustManager[]{trustManager}, null);

        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            logger.error("init SSLContext failed", e);
            throw new RuntimeException(e);
        }
        return sslContext;
    }

}
