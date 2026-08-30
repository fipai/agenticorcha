package com.nxin.common.utils;

import com.nxin.common.constants.Constants;
import org.apache.hc.client5.http.async.methods.SimpleHttpRequest;
import org.apache.hc.client5.http.async.methods.SimpleHttpRequests;
import org.apache.hc.client5.http.async.methods.SimpleHttpResponse;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.entity.mime.StringBody;
import org.apache.hc.client5.http.impl.async.CloseableHttpAsyncClient;
import org.apache.hc.client5.http.impl.async.HttpAsyncClients;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.io.HttpClientConnectionManager;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.core5.concurrent.FutureCallback;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.InputStreamEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.net.URIBuilder;
import org.apache.hc.core5.ssl.SSLContexts;
import org.apache.hc.core5.ssl.TrustStrategy;
import org.apache.hc.core5.util.Timeout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.KeyManagementException;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Apache httpclient5 工具类
 * <a href="https://mvnrepository.com/artifact/org.apache.httpcomponents.client5/httpclient5">https://mvnrepository.com/artifact/org.apache.httpcomponents.client5/httpclient5</a>
 *
 * v1 2023-12-14  待优版化
 *
 * @author slj
 * @date 2023/12/14 18:53
 **/
public class ApacheHttpClient5 {
    public static CloseableHttpClient httpClient;
    private static final Logger logger = LoggerFactory.getLogger(ApacheHttpClient5.class);

    static {
        logger.info("设置httpclient5超时时间,tls,连接池等属性");
        // 设置超时时间
        RequestConfig config = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(60000L))
                .setResponseTimeout(Timeout.ofMilliseconds(60000L)).build();
        // 未设置支持ssl
//		httpClient = HttpClients.custom().setDefaultRequestConfig(config).build();
        // httpclient5经测试不设置支持ssl，也能调用https接口
        try {
            httpClient = HttpClients.custom().setDefaultRequestConfig(config)
                    .setConnectionManager(getHttpClientConnectionManager()).build();
        } catch (KeyManagementException | NoSuchAlgorithmException | KeyStoreException e) {
            httpClient = HttpClients.createDefault();
            logger.warn("init httpclient5 with ssl pool failed, fallback to default client", e);
        }

    }

    private static HttpClientConnectionManager getHttpClientConnectionManager()
            throws NoSuchAlgorithmException, KeyStoreException, KeyManagementException {
        // 设置连接池最大连接数1000,最大并发数200，及支持ssl,tls
        return PoolingHttpClientConnectionManagerBuilder.create().setMaxConnTotal(1000).setMaxConnPerRoute(200)
                .setSSLSocketFactory(getSslConnectionSocketFactory()).build();
    }

    /**
     * 支持SSL
     *
     * @return SSLConnectionSocketFactory
     */
    private static SSLConnectionSocketFactory getSslConnectionSocketFactory()
            throws NoSuchAlgorithmException, KeyStoreException, KeyManagementException {
        TrustStrategy acceptingTrustStrategy = (x509Certificates, s) -> true;
        SSLContext sslContext = SSLContexts.custom().loadTrustMaterial(null, acceptingTrustStrategy).build();
        return new SSLConnectionSocketFactory(sslContext, new NoopHostnameVerifier());
        //链接tls版本协议，不指定也可以
//		return new SSLConnectionSocketFactory(sslContext,  new String[] {"TLSv1.1","TLSv1.2","TLSv1.3"},
//				  null, new NoopHostnameVerifier());

    }

    /**
     * get方式请求
     *
     * @param url url
     * @return String
     */
    public static String get(String url) {
        return get(url, null, null);
    }

    /**
     * @param url     url
     * @param headers headers
     * @param params  params
     * @return String
     */
    public static String get(String url, Map<String, Object> headers, Map<String, Object> params) {

        String resultContent = null;
        HttpGet httpGet = new HttpGet(url);

        // 1、设置header
        if (headers != null) {
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                httpGet.addHeader(entry.getKey(), entry.getValue());
            }
        }
        if (params != null && params.size() > 0) {
            // 表单参数
            List<NameValuePair> nvps = new ArrayList<>();
            // GET 请求参数，如果中文出现乱码需要加上URLEncoder.encode
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                nvps.add(new BasicNameValuePair(entry.getKey(), String.valueOf(entry.getValue())));
            }
            // 增加到请求 URL 中
            try {
                URI uri = new URIBuilder(new URI(url)).addParameters(nvps).build();
                httpGet.setUri(uri);
            } catch (URISyntaxException e) {
                throw new RuntimeException(e);
            }

        }

        try (CloseableHttpResponse response = httpClient.execute(httpGet)) {
            // 获取状态码
            logger.debug("httpclient5 get status, version={}, code={}, reason={}", response.getVersion(), response.getCode(),
                    response.getReasonPhrase());
            HttpEntity entity = response.getEntity();
            // 获取响应信息
            resultContent = EntityUtils.toString(entity, "UTF-8");
            logger.info("httpclient5 get end url=" + url + "headers=" + headers + ",params=" + params + ",result=" + resultContent);
            // 确保流被完全消费
            EntityUtils.consume(entity);
        } catch (Exception e) {
            logger.error("Exception httpclient5 get url={}, headers={}, params={}", url, headers, params, e);
            logger.info("Exception httpclient5 get url=" + url + "headers=" + headers + ",params=" + params + ",exception=" + Arrays.toString(e.getStackTrace()));

        }

        return resultContent;
    }

    /**
     * post form请求
     *
     * @param url     url
     * @param headers headers
     * @param params  params
     * @return String
     */
    public static String postForm(String url, Map<String, String> headers, Map<String, Object> params) {
        logger.info("httpclient5 postForm start url=" + url + "headers=" + headers + ",params=" + params);

        String result = null;
        HttpPost httpPost = new HttpPost(url);
        // 设置header
        if (headers != null) {
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                httpPost.addHeader(entry.getKey(), String.valueOf(entry.getValue()));
            }
        }
        httpPost.addHeader("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
        // 表单参数
        List<NameValuePair> nvps = new ArrayList<>();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            nvps.add(new BasicNameValuePair(entry.getKey(), String.valueOf(entry.getValue())));
        }
        //注意编码为UTF-8,否则中文会出现乱码
        httpPost.setEntity(new UrlEncodedFormEntity(nvps, StandardCharsets.UTF_8));

        try (CloseableHttpResponse response = httpClient.execute(httpPost)) {
            logger.debug("httpclient5 postForm status, version={}, code={}, reason={}", response.getVersion(), response.getCode(),
                    response.getReasonPhrase());

            HttpEntity entity = response.getEntity();
            // 获取响应信息
            result = EntityUtils.toString(entity, "UTF-8");
            logger.info("httpclient5 postForm end url=" + url + "headers=" + headers + ",params=" + params + ",result=" + result);

            // 确保流被完全消费
            EntityUtils.consume(entity);
        } catch (Exception e) {
            logger.error("Exception httpclient5 postForm url={}, headers={}, params={}", url, headers, params, e);
            logger.info("Exception httpclient5 postForm url=" + url + "headers=" + headers + ",params=" + params + ",exception=" + e.getStackTrace());

        }

        return result;
    }

    /**
     * post multipart form请求
     *
     * @param url     url
     * @param headers headers
     * @param params  params
     * @return String
     */
    public static String postMultipartForm(String url, Map<String, String> headers, Map<String, Object> params) {
        HttpPost httpPost = new HttpPost(url);
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                httpPost.addHeader(entry.getKey(), entry.getValue());
            }
        }
        if (params != null) {
            final MultipartEntityBuilder multipartEntityBuilder = MultipartEntityBuilder.create().setCharset(StandardCharsets.UTF_8);
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (value instanceof File) {
                    multipartEntityBuilder.addBinaryBody(key, (File) value);
                } else if (value instanceof byte[]) {
                    // 修复：不要硬编码 file.png，否则服务端会把 txt 等文件误识别为图片
                    // 约定：若 params 中带 fileName，则作为 multipart 的 filename
                    String filename = "file.png";
                    Object fileNameObj = params.get("fileName");
                    if (fileNameObj != null && !String.valueOf(fileNameObj).trim().isEmpty()) {
                        filename = encodeMultipartFilename(String.valueOf(fileNameObj).trim(), StandardCharsets.UTF_8);
                    }
                    multipartEntityBuilder.addBinaryBody(key, (byte[]) value, ContentType.DEFAULT_BINARY, filename);
                } else if (value instanceof InputStream) {
                    multipartEntityBuilder.addBinaryBody(key, (InputStream) value);
                } else {
                    StringBody comment = new StringBody(value.toString(), ContentType.TEXT_PLAIN.withCharset(StandardCharsets.UTF_8));
                    multipartEntityBuilder.addPart(key, comment);
                }
            }
            httpPost.setEntity(multipartEntityBuilder.build());
        }
        String result = null;
        try (CloseableHttpResponse response = httpClient.execute(httpPost)) {
            HttpEntity entity = response.getEntity();
            if (response.getCode() == Constants.HTTP_SUCCESS_STATUS) {
                // 获取响应信息
                result = EntityUtils.toString(entity, "UTF-8");
//                logger.info("httpclient5 postForm end url=" + url + "headers=" + headers + ",params=" + params + ",result=" + result);
                // 确保流被完全消费
                EntityUtils.consume(entity);
            }
            else {
                logger.error("接口异常异常：接口：{},返回：{}", httpPost.getRequestUri(), response);
            }
            return result;

        } catch (Exception e) {
            logger.error("Exception httpclient5 postMultipartForm url={},exception={}",url,e.getLocalizedMessage());
        }

        return result;
    }

    /**
     * multipart 的 filename 编码。
     * 说明：这里不做 URL 编码，直接将 filename 按 UTF-8（或传入 charset）转为字节，再按 ISO-8859-1 映射，
     * 以便在 Content-Disposition 的 filename 参数中传输（不少服务端实现可正确还原）。
     */
    private static String encodeMultipartFilename(String filename, Charset charset) {
        if (filename == null || filename.isEmpty()) {
            return filename;
        }
        return new String(filename.getBytes(charset), StandardCharsets.ISO_8859_1);
    }


    /**
     * post form请求,返回Response，有些请求需要拿到header
     *
     * @param url     url
     * @param headers headers
     * @param params  params
     * @return String
     */
    public static CloseableHttpResponse postFormReturnResponse(String url, Map<String, Object> headers,
                                                               Map<String, Object> params) {
        CloseableHttpResponse response = null;
        HttpPost httpPost = new HttpPost(url);
        httpPost.addHeader("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");

        // 设置header
        if (headers != null) {
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                httpPost.addHeader(entry.getKey(), entry.getValue());
            }
        }
        // 表单参数
        List<NameValuePair> nvps = new ArrayList<>();
        // POST 请求参数
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            nvps.add(new BasicNameValuePair(entry.getKey(), String.valueOf(entry.getValue())));
        }
        httpPost.setEntity(new UrlEncodedFormEntity(nvps, StandardCharsets.UTF_8));

        try {
            response = httpClient.execute(httpPost);
//			Header[] header=response.getHeaders();
            logger.debug("httpclient5 postFormReturnResponse status, version={}, code={}, reason={}", response.getVersion(),
                    response.getCode(), response.getReasonPhrase());
//
//			HttpEntity entity = response.getEntity();
//			// 获取响应信息
//			result = EntityUtils.toString(entity);
//			// 确保流被完全消费
//			EntityUtils.consume(entity);
        } catch (Exception e) {
            logger.error("Exception postFormReturnResponse url={},exception={}",url,e.getLocalizedMessage());
        }
        return response;
    }

    /**
     * post json请求
     *
     * @param url url
     * @param jsonBody jsonBody
     * @return String
     */
    public static String postJson(String url, String jsonBody) {
        logger.info("httpclient5 postJson start url=" + url + ",jsonBody=" + jsonBody);

        String result = null;
        HttpPost httpPost = new HttpPost(url);
        httpPost.addHeader("Content-Type", "application/json;charset=UTF-8");
        httpPost.setEntity(new StringEntity(jsonBody, ContentType.APPLICATION_JSON));

        try (CloseableHttpResponse response = httpClient.execute(httpPost)) {
            // 获取响应信息
            result = EntityUtils.toString(response.getEntity(), "UTF-8");
        } catch (IOException | ParseException e) {
            logger.error("Exception postJson url={},jsonBody={},exception={}",url,jsonBody,e.getLocalizedMessage());
        }
        return result;
    }

    /**
     * post stream请求(file,json,xml转stream)
     *
     * @param url url
     * @param params params
     * @return String
     */
    public static String postStream(String url, String params, ContentType contentType) {
        String result = null;
        final HttpPost httppost = new HttpPost(url);
        InputStream inputStream = new ByteArrayInputStream(new String(params).getBytes());
        final InputStreamEntity reqEntity = new InputStreamEntity(inputStream, -1, contentType);
        // 也可以使用 FileEntity 的形式
        // FileEntity reqEntity = new FileEntity(new File(params),
        // ContentType.APPLICATION_JSON);

        httppost.setEntity(reqEntity);
        try (final CloseableHttpResponse response = httpClient.execute(httppost)) {
            logger.debug("----------------------------------------");
            logger.debug("{} {}", response.getCode(), response.getReasonPhrase());
            result = EntityUtils.toString(response.getEntity(), "UTF-8");
            logger.debug("{}", result);
        } catch (Exception e) {
            logger.error("Exception httpclient5 postJson url={}", url, e);
        }
        return result;
    }

    /**
     * getAsync异步请求，回调获取结果
     *
     * @param url url
     * @return String
     */
    public static String getAsync(String url) {
        try (CloseableHttpAsyncClient httpclient = HttpAsyncClients.createDefault()) {
            // 开始 http clinet
            httpclient.start();
            // 根据请求响应情况进行回调操作
//            CountDownLatch latch = new CountDownLatch(1);
            SimpleHttpRequest request = SimpleHttpRequests.get(url);
            httpclient.execute(request, new FutureCallback<SimpleHttpResponse>() {
                @Override
                public void completed(SimpleHttpResponse response2) {
//                    latch.countDown();
                    logger.info("getAsync:{}->{}", request.getRequestUri(), response2.getCode());
                }

                @Override
                public void failed(Exception ex) {
//                    latch.countDown();
                    logger.error("getAsync:{} failed", request.getRequestUri(), ex);
                }

                @Override
                public void cancelled() {
//                    latch.countDown();
                    logger.warn("getAsync:{} cancelled", request.getRequestUri());
                }

            });
//            latch.await();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return null;
    }

    public static void main(String[] args) {
        String newPayUrl = "http://localhost:8080/test/jsp/test.jsp";
        String response = postJson(newPayUrl, "{'key1':'123'}");
        logger.info("{}", response);

    }


}
