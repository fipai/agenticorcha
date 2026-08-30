package com.nxin.common.utils;

import com.nxin.common.constants.Constants;
import com.nxin.common.exception.ServiceException;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class OkHttpClientManager {
    private static final Logger logger = LoggerFactory.getLogger(OkHttpClientManager.class);
    private static OkHttpClientManager okHttpClientManager;
    public static ConnectionPool connectionPool = new ConnectionPool(5, 1, TimeUnit.MINUTES);

    private static OkHttpClient getOkHttpClient(Integer timeout) {
        if (null == timeout) {
            timeout = Constants.DEFAULT_TIMEOUT;
        }
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectionPool(connectionPool)
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .writeTimeout(timeout, TimeUnit.MILLISECONDS);
        return builder.build();
    }

    public static OkHttpClientManager getInstance() {
        if (okHttpClientManager == null) {
            okHttpClientManager = new OkHttpClientManager();
        }
        return okHttpClientManager;
    }


    /**
     * get请求
     *
     * @param url url
     */
    private String get(String url, Map<String, String> headParam, Integer timeout) throws Exception {
        OkHttpClient okHttpClient = this.getOkHttpClient(timeout);
        Request.Builder build = new Request.Builder();
        if (null != headParam && !headParam.isEmpty()) {
            for (String key : headParam.keySet()) {
                build.header(key, headParam.get(key));
            }
        }
        Request request = build.url(url).build();
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }
    }

    /**
     * post请求
     *
     * @param url    url
     * @param params params
     */
    private String post(String url, Map<String, String> params, Map<String, String> headParam, Integer timeout) throws Exception {
        OkHttpClient okHttpClient = this.getOkHttpClient(timeout);
        FormBody.Builder build = new FormBody.Builder();
        if (null != params && params.size() > 0) {
            for (String key : params.keySet()) {
                build.add(key, params.get(key));
            }
        }
        RequestBody requestBody = build.build();
        Request.Builder requestBuild = new Request.Builder();
        if (null != headParam && headParam.size() > 0) {
            for (String key : headParam.keySet()) {
                requestBuild.header(key, headParam.get(key));
            }
        }
        Request request = requestBuild
                .url(url)
                .post(requestBody)
                .build();
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }

    }

    /**
     * post请求
     *
     * @param url url
     */
    private String post(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        RequestBody requestBody = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body);

        Request.Builder build = new Request.Builder();

        if (null != headParam && headParam.size() > 0) {
            for (String key : headParam.keySet()) {
                build.header(key, headParam.get(key));
            }
        }
        Request request = build.url(url).post(requestBody)
                .build();
        OkHttpClient okHttpClient = this.getOkHttpClient(timeout);
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }

    }

    /**
     * put请求
     * @param url
     * @param body
     * @param headParam
     * @param timeout
     * @return
     * @throws Exception
     */
    private String put(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        RequestBody requestBody = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body);

        Request.Builder build = new Request.Builder();

        if (null != headParam && headParam.size() > 0) {
            for (String key : headParam.keySet()) {
                build.header(key, headParam.get(key));
            }
        }
        Request request = build.url(url).put(requestBody)
                .build();
        OkHttpClient okHttpClient = this.getOkHttpClient(timeout);
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }
    }
    /**
     * delete请求
     *
     * @param url url
     */
    private String delete(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        RequestBody requestBody = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body);

        Request.Builder build = new Request.Builder();

        if (null != headParam && headParam.size() > 0) {
            for (String key : headParam.keySet()) {
                build.header(key, headParam.get(key));
            }
        }
        Request request = build.url(url).delete(requestBody)
                .build();
        OkHttpClient okHttpClient = this.getOkHttpClient(timeout);
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }

    }


    //get请求 无参
    public static String getRequest(String url, Map<String, String> headParam, Integer timeout) throws Exception {
        return getInstance().get(url, headParam, timeout);
    }

    //get请求 有参
    public static String getRequest(String url, Map<String, String> params, Map<String, String> headParam, Integer timeout) throws Exception {
        if (null != params && params.size() > 0) {
            StringBuilder stringBuilder = new StringBuilder();
            stringBuilder.append(url)
                    .append("?");

            for (Map.Entry<String, String> entry : params.entrySet()) {
                stringBuilder.append(entry.getKey())
                        .append("=")
                        .append(entry.getValue())
                        .append("&");
            }
            url = stringBuilder.substring(0, stringBuilder.length() - 1);
        }
        return getInstance().get(url, headParam, timeout);
    }


    //post请求
    public static String postRequest(String url, Map<String, String> params, Map<String, String> headParam, Integer timeout) throws Exception {
        return getInstance().post(url, params, headParam, timeout);
    }

    // delete
    //post请求
    public static String deleteRequest(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        return getInstance().delete(url, body, headParam, timeout);
    }

    //post请求
    public static String postRequest(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        return getInstance().post(url, body, headParam, timeout);
    }
    public static String putRequest(String url, String body, Map<String, String> headParam, Integer timeout) throws Exception {
        return getInstance().put(url, body, headParam, timeout);
    }


    /**
     * post upload file
     *
     * @param url url
     */
    private static String postUpload(String url, File file, Integer timeout) throws Exception {
        MultipartBody multipartBody = new MultipartBody.Builder()
                //添加文件
                //RequestBody.create用于接收MediaType.parse
                //MediaType.parse("text/plain")  指定文件上传的类型
                .addFormDataPart("file", file.getName(), RequestBody.create(MediaType.parse("multipart/form-data"), file))
                .build();

        //创建请求对象，url参数为域名
        //post() 默认就是get请求,所以要指明是post请求。post参数：必须传入一个请求体,例如：new RequestBody()
        //build返回Request实例对象
        Request request = new Request.Builder()
                .url(url)
                .post(multipartBody)
                .addHeader("Referer", "https://zfhapi.nxin.com/")
                .build();
        OkHttpClient okHttpClient = getOkHttpClient(timeout);
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error(String.format("%s请求错误,错误码%s", url, response.code()));
            throw new ServiceException(String.valueOf(response.code()));
        }
    }

    /**
     * post upload file
     *
     * @param request request
     */
    public static String postUpload(Request request, Integer timeout) throws Exception {
        OkHttpClient okHttpClient = getOkHttpClient(timeout);
        Response response = okHttpClient.newCall(request).execute();
        if (response.isSuccessful()) {
            return response.body().string();
        }
        else {
            response.body().string();
            logger.error("{}请求错误,错误码{}", request.url(), response.code());
            throw new ServiceException(String.valueOf(response.code()));
        }
    }


    public static void main(String[] args) throws Exception {
//        String resp=getRequest("http://gateway-admin.t.nxin.com/api/list",null);
//        Map<String,String> params=new HashMap<>();
//        params.put("postId","45814");
//        params.put("commentContent","4343434");
//        params.put("userId","31315");
//        String resp=postRequest("http://nxincms.t.nxin.com/api/addComment",params,null);
        String resp = postRequest("http://open.t.nxin.com/api/nxin.usercenter.enterprise.update/1.0", "{\"BO_ID\":\"1253723\",\"EnterpriseID\":\"634086739144001721\"}", null, null);
        logger.info("{}", resp);
    }
}
