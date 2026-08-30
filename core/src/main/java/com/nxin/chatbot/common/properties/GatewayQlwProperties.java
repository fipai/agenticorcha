package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.domain.PermissionPigFarm;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 农信网关 企联网接口
 * 网关外网host https://open.t.nxin.com
 * 网关内网host http://open.i.t.nxin.com
 * #网关接口
 * suiteAppUrl = https://open.t.nxin.com/api/nxin.qlwbase.suite.app.get/1.0
 * enterpriseSuiteUrl = https://open.t.nxin.com/api/nxin.qlwbase.suite.get/1.0
 * enterpriseAppUrl = https://open.t.nxin.com/api/nxin.qlwbase.apps.by.list/1.0
 * enterpriseSuitesAndAppsUrl = https://open.nxin.com/api/nxin.qlwbase.appmarket.list/1.0
 *
 * @author sunlingjun
 */
@Component
@ConfigurationProperties(prefix = "gatewayqlw")
@Data
public class GatewayQlwProperties {
    public static HttpClient client = HttpClient.newHttpClient();
    private Logger logger = LoggerFactory.getLogger(GatewayQlwProperties.class);
    private String suiteAppUrl;
    private String enterpriseSuiteUrl;
    private String enterpriseAppUrl;
    private String enterpriseSuitesAndAppsUrl;
    /**
     * http://open.i.t.nxin.com/inner/api/nxin.permission.user.power.threeenter.list/1.0
     */
    private String permissionPigFarmList;

    public List<Object> getAppListBySuiteIdFromQlw(String suiteId) {
        long start = System.currentTimeMillis();
        String url = suiteAppUrl + "?id=" + suiteId;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = null;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long end = System.currentTimeMillis();
            logger.info("请求套餐【{}】app列表：耗时：【{}ms】", suiteId, end - start);
        } catch (IOException | InterruptedException e) {
            logger.error("请求套餐app列表接口异常：套餐id->{}", suiteId, e);
        }
        List<Object> result = new ArrayList<>();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response.body());
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA);
            }
            else {
                logger.info("请求套餐app列表结果异常：套餐id->【{}】,【{}】,{}", suiteAppUrl, suiteId, response.body());
            }
        }
        return result;
    }


    public List<JSONObject> getSuiteListByEnterpriseIdFromQlw(String enterpriseId) {
        long start = System.currentTimeMillis();
        String url = enterpriseSuiteUrl + "?enterpriseid=" + enterpriseId;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = null;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long end = System.currentTimeMillis();
            logger.info("请求企业【{}】套餐列表：耗时：【{}ms】", enterpriseId, end - start);
        } catch (IOException | InterruptedException e) {
            logger.error("请求企业套餐列表接口异常：企业id->{}", enterpriseId, e);
        }
        List<JSONObject> result = new ArrayList<>();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response.body());
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA).toJavaList(JSONObject.class);
            }
            else {
                logger.info("请求企业套餐列表结果异常：企业id->【{}】,【{}】,{}", enterpriseSuiteUrl, enterpriseId, response.body());
            }
        }
        return result;
    }

    public List<JSONObject> getAppListByEnterpriseIdFromQlw(String enterpriseId) {
        long start = System.currentTimeMillis();
        String url = enterpriseAppUrl + "?enterpriseid=" + enterpriseId;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = null;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long end = System.currentTimeMillis();
            logger.info("请求企业【{}】app列表：耗时：【{}ms】", enterpriseId, end - start);
        } catch (IOException | InterruptedException e) {
            logger.error("请求企业app列表接口异常：企业id->{}", enterpriseId, e);
        }
        List<JSONObject> result = new ArrayList<>();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response.body());
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA).toJavaList(JSONObject.class);
            }
            else {
                logger.info("请求企业app列表结果异常：企业id->【{}】,【{}】,{}", enterpriseAppUrl, enterpriseId, response.body());
            }
        }
        return result;
    }

    public JSONObject getSuitesAndAppsListByEnterpriseIdFromQlw(String enterpriseId) {
        long start = System.currentTimeMillis();
        String url = enterpriseSuitesAndAppsUrl + "?enterpriseid=" + enterpriseId;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> response = null;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long end = System.currentTimeMillis();
            logger.info("请求企业【{}】套餐应用列表：耗时：【{}ms】", enterpriseId, end - start);
        } catch (IOException | InterruptedException e) {
            logger.error("请求企业套餐应用列表接口异常：企业id->【{}】,【{}】", enterpriseSuitesAndAppsUrl, enterpriseId, e);
        }
        JSONObject result = new JSONObject(2);
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response.body());
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONObject(Constants.DATA);
            }
            else {
                logger.info("请求企业套餐应用列列表结果异常：企业id->【{}】,【{}】,{}", enterpriseSuitesAndAppsUrl, enterpriseId, response.body());
            }
        }
        return result;
    }

    public List<String> getAppIdListByEnterpriseIdFromQlw(String enterpriseId) {
        List<String> result = new ArrayList<>();
        List<JSONObject> appList = getAppListByEnterpriseIdFromQlw(enterpriseId);
        if (null != appList && appList.size() > 0) {
            result = appList.stream().map(c -> c.getString("Id")).collect(Collectors.toList());
        }
        return result;
    }


    public List<PermissionPigFarm> getPermissionPigFarmList(String boId, String type, String enterpriseId) {
        long start = System.currentTimeMillis();
        String url = permissionPigFarmList + "?open_req_src=" + Constants.PROJECT_NAME;
        HashMap<String, String> params = new HashMap<>(3);
        params.put("boid", boId);
        params.put("type", type);
        if (StringUtils.isNotEmpty(enterpriseId)) {
            params.put("enterpriseid", enterpriseId);
        }
        String response = HttpClientService.doPostForm(url, null, params, null);
        long end = System.currentTimeMillis();
        logger.info("【网关接口】权限中心-有权限猪场列表接口：耗时：【{}ms】,参数：{}", end - start, params);
        List<PermissionPigFarm> result = new ArrayList<>();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return JSONArray.parseArray(jsonObject.getString(Constants.DATA), PermissionPigFarm.class);
            }
            else {
                logger.info("【结果异常】【网关接口】权限中心-有权限猪场列表接口：【{}】", url);
            }
        }
        return result;
    }


}
