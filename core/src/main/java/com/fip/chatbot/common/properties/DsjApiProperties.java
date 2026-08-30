package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;


/**
 * 农信网关：大数据接口
 *
 * @author sunlingjun
 * @date 2023/07/05 10:42
 **/
@Component
@ConfigurationProperties(prefix = "dsjapi")
@Data
public class DsjApiProperties {
    /**
     * 大数据api 正式域名
     */
    private static final String DSJAPI_HOST_OF_PRO = "http://dsjapi.i.nxin.com/";
    private Logger logger = LoggerFactory.getLogger(DsjApiProperties.class);
    private String host;
    private String metabaseApi;


    /**
     * 0、metabaseApi 通用接口
     *
     * @param jsonString 参数
     * @param timeout    超时时间 单位秒
     * @return 数据
     */
    public JSONObject getMetabaseData(String jsonString, long timeout) {
        long start = System.currentTimeMillis();
        String url = host + metabaseApi;
        String response = HttpClientService.doPostJson(url, null, jsonString, timeout);
        long end = System.currentTimeMillis();
        logger.info("【metabaseApi】请求大数据通用接口：耗时：【{}ms】,参数：{}", end - start, jsonString);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject;
            }
            else {
                logger.info("【结果异常】【metabaseApi】请求大数据通用接口：【{}】", url);
            }
        }
        return result;
    }

    /**
     * 1、metabaseApi 通用接口
     *
     * @return 数据
     */
    public JSONArray getArrayData(String jsonString, long timeout) {
        long start = System.currentTimeMillis();
        String url = host + metabaseApi;
        String response = HttpClientService.doPostJson(url, null, jsonString, timeout);
        long end = System.currentTimeMillis();
        logger.info("【metabaseApi】请求大数据通用接口：耗时：【{}ms】,参数：{}, url:【{}】 response:【{}】", end - start, jsonString, url, response);
        JSONArray result = new JSONArray();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA);
            }
            else {
                logger.info("【结果异常】【metabaseApi】请求大数据通用接口：【{}】", url);
            }
        }
        return result;
    }

    /**
     * 2、metabaseApi 通用接口
     *
     * @return 数据
     */
    public JSONObject getObjectData(String jsonString) {
        long start = System.currentTimeMillis();
        String url = host + metabaseApi;
        String response = HttpClientService.doPostJson(url, null, jsonString, 5);
        long end = System.currentTimeMillis();
        logger.info("【metabaseApi】请求大数据metabaseApi通用接口：耗时：【{}ms】", end - start);

        JSONObject result = new JSONObject();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONObject(Constants.DATA);
            }
            else {
                logger.info("【结果异常】【metabaseApi】请求大数据metabaseApi通用接口：【{}】", url);
            }
        }
        return result;
    }


    /**
     * ## 1、获取 猪场数据
     *
     * @param ids boId
     * @return 企业列表
     */
    public JSONObject getPigFarmData(String ids) {
        JSONObject p1 = new JSONObject(4);
        //1337
        p1.put("guid", "2BA32CD0-00D6-4067-8E81-D881127CD5D5");
        p1.put("type", "11");
        p1.put("pigfarmIds", ids);
        return getMetabaseData(p1.toJSONString(), 5);
    }


    /**
     * metabaseApi 自定义报表
     *
     * @return 数据
     */
    public JSONArray getArrayDataOfReportDefine(String guid, String jsonString) {
        long start = System.currentTimeMillis();
        String url = DSJAPI_HOST_OF_PRO + "api/metaBase/" + guid + "/data";
        String response = HttpClientService.doPostJson(url, null, jsonString, 10);
        long end = System.currentTimeMillis();
        logger.info("【metabaseApi】请求大数据自定报表接口：耗时：【{}ms】,参数：{}", end - start, jsonString);
        JSONArray result = new JSONArray();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject.getJSONArray(Constants.DATA);
            }
            else {
                logger.error("【结果异常】【metabaseApi】请求大数据自定报表接口：【{}】", url);
            }
        }
        return result;
    }

    /**
     * metabaseApi 自定义报表(带分页数据)
     *
     * @return 数据
     */
    public JSONObject getArrayDataOfReportDefineWithPage(String guid, String jsonString) {
        long start = System.currentTimeMillis();
        String url = DSJAPI_HOST_OF_PRO + "api/metaBase/" + guid + "/data";
        String response = HttpClientService.doPostJson(url, null, jsonString, 10);
        long end = System.currentTimeMillis();
        logger.info("【metabaseApi】请求大数据自定报表接口(带分页数据)：耗时：【{}ms】,参数：{}", end - start, jsonString);
        JSONObject result = new JSONObject();
        JSONObject jsonObject;
        if (response != null) {
            jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                result.put(Constants.DATA, jsonObject.getJSONArray(Constants.DATA));
                result.put(Constants.PAGE_INFO, jsonObject.getJSONObject(Constants.PAGE_INFO));
                return result;
            }
            else {
                logger.error("【结果异常】【metabaseApi】请求大数据自定报表接口(带分页数据)：【{}】", url);
            }
        }
        return result;
    }


}
