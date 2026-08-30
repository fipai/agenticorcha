package com.nxin.chatbot.common.elasticsearch;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.ctrip.framework.apollo.spring.annotation.EnableApolloConfig;
import org.apache.http.Header;
import org.apache.http.HttpHost;
import org.apache.http.message.BasicHeader;
import org.apache.http.util.EntityUtils;
import org.elasticsearch.client.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
/**
 * es工具类
 * @author slj
 */
@Configuration
@EnableApolloConfig
@EnableAsync(proxyTargetClass = true)
public class ElasticSearchUtil {
    /**
     * host ip
     */
    private static final String ELASTIC_SEARCH_HOST = resolveApolloOrSystem("elasticSearch.host", "127.0.0.1");
    /**
     * username  password  //"elastic:ScRNEtISPM34COau"
     */
    private static final String ELASTIC_SEARCH_USERNAME_AND_PASSWORD = resolveApolloOrSystem("elasticSearch.up", "elastic:elastic");
    /**
     * ElasticSearchHelper单例
     */
    private static ElasticSearchUtil instance = null;
    /**
     * Rest客户端
     */
    private final RestClient client;

    /**
     * 单例内部操作工作类
     */
    public ElasticSearchUtil() {
        String[] hosts = ELASTIC_SEARCH_HOST.split(",");
        HttpHost[] httpHosts = new HttpHost[hosts.length];
        for (int i = 0; i < hosts.length; i++) {
            httpHosts[i] = new HttpHost(hosts[i].trim(), 9200, "http");
        }
        RestClientBuilder builder = RestClient.builder(httpHosts);
        Header[] defaultHeaders = new Header[]{new BasicHeader(
                "Authorization",
                "Basic " + Base64.getEncoder().encodeToString(ELASTIC_SEARCH_USERNAME_AND_PASSWORD.getBytes()))};
        builder.setDefaultHeaders(defaultHeaders);
        builder.setMaxRetryTimeoutMillis(30000);
        client = builder.build();
    }

    private static String resolveApolloOrSystem(String key, String defaultValue) {
        String apolloValue = ConfigService.getAppConfig().getProperty(key, null);
        if (apolloValue != null && !apolloValue.isBlank()) {
            return apolloValue;
        }
        String systemValue = System.getProperty(key);
        if (systemValue != null && !systemValue.isBlank()) {
            return systemValue;
        }
        return defaultValue;
    }

    /**
     * ElasticSearchHelper单例获取
     *
     * @return 单例
     */
    public synchronized static ElasticSearchUtil getInstance() {
        if (instance == null) {
            instance = new ElasticSearchUtil();
        }
        return instance;
    }

    /**
     * 发起ES同步请求并得到响应
     *
     * @param method  Http方法，如GET、POST、PUT、DELETE、HEAD
     * @param path    ES请求路径
     * @param content ES请求内容，POST与PUT需要，JSON格式
     * @return ES响应内容，JSON格式
     */
    public String RequestSync(String method, String path, String content) throws IOException {
        Request request = new Request(method, path);
        request.setJsonEntity(content);
        Response response = client.performRequest(request);
        return EntityUtils.toString(response.getEntity());
    }

    /**
     * 发起ES异步请求
     *
     * @param method   Http方法，如GET、POST、PUT、DELETE、HEAD
     * @param path     ES请求路径
     * @param content  ES请求内容，POST与PUT需要，JSON格式
     * @param callback 异步请求回调，示例如下：
     *                 new ResponseListener() {
     *                 \@Override
     *                 public void onSuccess(Response response) {}
     *                 \@Override
     *                 public void onFailure(Exception exception) {}
     */
    public void RequestAsync(String method, String path, String content, ResponseListener callback) {
        Request request = new Request(method, path);
        request.setJsonEntity(content);
        client.performRequestAsync(request, callback);
    }

    /**
     * 从Resource配置中获取请求格式
     *
     * @param configPath Resource内相对路径配置
     * @return Json请求格式
     */
    public JSONObject GetRequestFormats(String configPath) {
        try {
            ClassLoader classLoader = getClass().getClassLoader();
            InputStream in = classLoader.getResourceAsStream(configPath);
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int length;
            while ((length = in.read(buffer)) != -1) {
                result.write(buffer, 0, length);
            }
            return JSON.parseObject(result.toString(StandardCharsets.UTF_8));
        } catch (IOException err) {
            return null;
        }
    }

}
