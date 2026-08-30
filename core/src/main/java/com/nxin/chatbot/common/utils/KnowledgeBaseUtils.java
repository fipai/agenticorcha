package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.google.common.collect.Lists;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.entity.mime.FileBody;
import org.apache.hc.client5.http.entity.mime.HttpMultipartMode;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;


/**
 * @Description: 知识库工具类
 * @Author: wenyongyuan
 * @Date: 2023/11/15
 **/
@Slf4j
public class KnowledgeBaseUtils {

    /**
     * 1成功。0失败
     */
    public static final int FAIL_CODE = 0;
    public static final int SUCCESS_CODE = 1;
    /**
     * 大模型知识库ip（自建）
     */
    private static final String COLLECTION_URL = ConfigService.getAppConfig().getProperty("collection.url", "10.212.70.22");

    /**
     * ragflow
     */
    private static final String RAGFLOW_URL = ConfigService.getAppConfig().getProperty("ragflow.domain", "http://10.212.70.22:80");

    private static final String RAGFLOW_API_KEY= ConfigService.getAppConfig().getProperty("ragflow.api.key", "");
    /**
     * 创建
     * 10.212.70.22:5000/create_collection
     * 参数collectionName
     *
     * @return
     */
    public static JSONObject createCollectionOfSelfCreated(String collectionName) {
        JSONObject failObj = new JSONObject();
        try {
            failObj.put("code", FAIL_CODE);
            failObj.put("message", "新建失败");
            // 使用POST方法
            String url = "http://" + COLLECTION_URL + ":5000/create_collection";
            log.info("url:【{}】", url);
            HttpPost httpPost = new HttpPost(url);
            List<BasicNameValuePair> params = Lists.newArrayListWithExpectedSize(1);
            params.add(new BasicNameValuePair("collectionName", collectionName));
            UrlEncodedFormEntity urlEncodedFormEntity = new UrlEncodedFormEntity(params, StandardCharsets.UTF_8);
            httpPost.setEntity(urlEncodedFormEntity);
            log.info("createCollectionOfSelfCreated() 请求参数 params:【{}】", params);
            CloseableHttpClient httpClient = HttpClients.custom().disableContentCompression().build();
            CloseableHttpResponse response = httpClient.execute(httpPost);
            int statusCode = response.getCode();
            log.info("createCollectionOfSelfCreated() 状态码 statusCode:【{}】", statusCode);
            if (statusCode != 200) {
                return failObj;
            }
            String result = EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
            log.info("createCollectionOfSelfCreated() result:【{}】", result);
            return JSONObject.parseObject(result);
        } catch (Exception e) {
            log.error("createCollectionOfSelfCreated() error!", e);
            return failObj;
        }
    }

    /**
     * ragflow  创建支持库
     * @param collectionName
     * @param description
     * @return
     */
    public static JSONObject createCollectionOfRagflow(String collectionName, String description) {
        JSONObject failObj = new JSONObject();
        try {
            failObj.put("code", FAIL_CODE);
            failObj.put("message", "新建失败");
            // 使用POST方法
            String url = RAGFLOW_URL + "/api/v1/datasets";
            log.info("url:【{}】", url);
            JSONObject param = new JSONObject();
            param.put("name", collectionName);
            if (StringUtils.isNotBlank(description)){
                param.put("description", description);
            }
            param.put("language", "Chinese");
            param.put("embedding_model", "BAAI/bge-large-zh-v1.5");
            param.put("permission", "team");
            HashMap<String, String> headerMap = new HashMap<>();
            headerMap.put("Content-Type", "application/json");
            headerMap.put("Authorization", "Bearer " + RAGFLOW_API_KEY);
            String s = HttpClientService.doPostJson(url, headerMap, JSONObject.toJSONString(param));
            JSONObject resultObj = JSONObject.parseObject(s);
            log.info("createCollectionOfRagflow() name:【{}】 返回结果:【{}】", collectionName, resultObj);
            return resultObj;
        } catch (Exception e) {
            log.error("createCollectionOfRagflow() error!", e);
            return failObj;
        }
    }

    /**
     * 导入
     * 10.212.70.22:5000/import_knowledge
     * 参数collectionName
     *
     * @return
     */
    public static JSONObject importKnowledge(String collectionName, MultipartFile file, int encodeTitleOnly) {
        JSONObject failObj = new JSONObject();
        failObj.put("code", FAIL_CODE);
        failObj.put("message", "导入失败！");
        String url = "http://" + COLLECTION_URL + ":5000/import_knowledge";
        try {
            HttpClient httpClient = HttpClients.createDefault();
            HttpPost httpPost = new HttpPost(url);
            File fileParam = convertMultipartFileToFile(file);
            MultipartEntityBuilder multipartEntityBuilder = MultipartEntityBuilder.create();
            multipartEntityBuilder.addPart("file", new FileBody(fileParam));
            multipartEntityBuilder.addTextBody("collectionName", collectionName);
            multipartEntityBuilder.addTextBody("encodeTitleOnly", encodeTitleOnly + "");
            httpPost.setEntity( multipartEntityBuilder.build());
            CloseableHttpResponse response = (CloseableHttpResponse) httpClient.execute(httpPost);
            int statusCode = response.getCode();
            log.info("importKnowledge() collectionName：【{}】返回的结果是：【{}】", collectionName, statusCode);
            // 删除临时文件
            boolean delete = fileParam.delete();
            log.info("删除临时文件：【{}】 result:【{}】", fileParam.getAbsolutePath(), delete);
            if (statusCode != 200) {
                return failObj;
            }
            String responseBody = EntityUtils.toString(response.getEntity());
            log.info("importKnowledge() collectionName：【{}】返回的结果是：【{}】", collectionName, responseBody);
            return JSONObject.parseObject(responseBody);
        } catch (Exception e) {
            log.error("importKnowledge() error!", e);
            return failObj;
        }
    }

    /**
     * 导入
     * 10.212.70.22:5000/import_knowledge
     * 参数collectionName
     *
     * @return
     */
    public static JSONObject importKnowledgeOfRagflow(String databaseId, MultipartFile multipartFile) {
        JSONObject failObj = new JSONObject();
        failObj.put("code", FAIL_CODE);
        failObj.put("message", "导入失败！");
        String url = RAGFLOW_URL + "/api/v1/datasets/" + databaseId + "/documents";
        try {
            HttpClient httpClient = HttpClients.createDefault();
            HttpPost httpPost = new HttpPost(url);
            httpPost.setHeader("Authorization", "Bearer " + RAGFLOW_API_KEY);
            MultipartEntityBuilder multipartEntityBuilder = MultipartEntityBuilder.create();
            multipartEntityBuilder.setCharset(StandardCharsets.UTF_8);
            // 注意 这里很重要 不设置中文名称会乱码
            multipartEntityBuilder.setMode(HttpMultipartMode.LEGACY);
            multipartEntityBuilder.addBinaryBody("file", multipartFile.getInputStream(), ContentType.DEFAULT_BINARY,
                    multipartFile.getOriginalFilename());
            httpPost.setEntity(multipartEntityBuilder.build());
            CloseableHttpResponse response = (CloseableHttpResponse) httpClient.execute(httpPost);
            int statusCode = response.getCode();
            log.info("importKnowledgeOfRagflow() databaseId：【{}】返回的结果是：【{}】", databaseId, statusCode);
            if (statusCode != 200) {
                return failObj;
            }
            String responseBody = EntityUtils.toString(response.getEntity());
            log.info("importKnowledgeOfRagflow() collectionName：【{}】返回的结果是：【{}】", databaseId, responseBody);
            return JSONObject.parseObject(responseBody);
        } catch (Exception e) {
            log.error("importKnowledgeOfRagflow() error!", e);
            return failObj;
        }
    }

    /**
     * 解析文件
     * @param documentId
     * @param databaseId
     * @return
     */
    public static JSONObject analysisDocumentOfRagflow(String documentId, String databaseId) {
        log.info("analysisDocumentOfRagflow() 开始分析文档：【{}】,databaseId:【{}】", documentId, databaseId);
        JSONObject failObj = new JSONObject();
        try {
            failObj.put("code", FAIL_CODE);
            failObj.put("message", "新建失败");
            // 使用POST方法
            String url = RAGFLOW_URL + "/api/v1/datasets/"+ databaseId + "/chunks";
            log.info("url:【{}】", url);
            JSONObject param = new JSONObject();
            List<String> list = Collections.singletonList(documentId);
            param.put("document_ids", list);
            HashMap<String, String> headerMap = new HashMap<>();
            headerMap.put("Content-Type", "application/json");
            headerMap.put("Authorization", "Bearer " + RAGFLOW_API_KEY);
            String s = HttpClientService.doPostJson(url, headerMap, JSONObject.toJSONString(param));
            JSONObject resultObj = JSONObject.parseObject(s);
            log.info("analysisDocumentOfRagflow() documentId:【{}】 返回结果:【{}】", documentId, resultObj);
            return resultObj;
        } catch (Exception e) {
            log.error("analysisDocumentOfRagflow() error!", e);
            return failObj;
        }
    }


    /**
     * 删除知识库
     * @param collectionName
     * @return
     */
    public static JSONObject deleteCollection(String collectionName) {
        JSONObject failObj = new JSONObject();
        try {
            failObj.put("code", FAIL_CODE);
            failObj.put("message", "删除失败");
            // 使用POST方法
            String url = "http://" + COLLECTION_URL + ":5000/drop_collection";
            log.info("url:【{}】", url);
            HttpPost httpPost = new HttpPost(url);
            List<BasicNameValuePair> params = Lists.newArrayListWithExpectedSize(1);
            params.add(new BasicNameValuePair("collectionName", collectionName));
            UrlEncodedFormEntity urlEncodedFormEntity = new UrlEncodedFormEntity(params, StandardCharsets.UTF_8);
            httpPost.setEntity(urlEncodedFormEntity);
            log.info("deleteCollection() 请求参数 params:【{}】", params);
            CloseableHttpClient httpClient = HttpClients.custom().disableContentCompression().build();
            CloseableHttpResponse response = httpClient.execute(httpPost);
            int statusCode = response.getCode();
            log.info("deleteCollection() 状态码 statusCode:【{}】", statusCode);
            if (statusCode != 200) {
                return failObj;
            }
            String result = EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
            log.info("deleteCollection() result:【{}】", result);
            return JSONObject.parseObject(result);
        } catch (Exception e) {
            log.error("deleteCollection() error!", e);
            return failObj;
        }
    }

    /**
     * 删除知识库
     * @param id
     * @return
     */
    public static JSONObject deleteCollectionOfRagflow(String id) {
        JSONObject failObj = new JSONObject();
        try {
            failObj.put("code", FAIL_CODE);
            failObj.put("message", "删除失败");
            // 使用POST方法
            String url = RAGFLOW_URL + "/api/v1/datasets";
            log.info("url:【{}】", url);
            JSONObject param = new JSONObject();
            param.put("ids", Collections.singletonList(id));
            HashMap<String, String> headerMap = new HashMap<>();
            headerMap.put("Content-Type", "application/json");
            headerMap.put("Authorization", "Bearer " + RAGFLOW_API_KEY);
            String s = OkHttpClientManager.deleteRequest(url, JSONObject.toJSONString(param), headerMap, 10000 );
            JSONObject resultObj = JSONObject.parseObject(s);
            log.info("deleteCollectionOfRagflow() id:【{}】 返回结果:【{}】", id, resultObj);
            return  resultObj;
        } catch (Exception e) {
            log.error("deleteCollectionOfRagflow() error!", e);
            return failObj;
        }
    }

    /**
     * multipartFile 转file
     *
     * @param multipartFile
     * @return
     * @throws IOException
     */
    public static File convertMultipartFileToFile(MultipartFile multipartFile) throws IOException {
        File file = new File(Objects.requireNonNull(multipartFile.getOriginalFilename()));
        FileUtils.writeByteArrayToFile(file, multipartFile.getBytes());
        return file;
    }

}
