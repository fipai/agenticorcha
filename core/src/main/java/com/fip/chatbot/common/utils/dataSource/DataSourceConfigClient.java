package com.nxin.chatbot.common.utils.dataSource;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.arithmetic.DataSourceConfig;
import com.nxin.chatbot.digital.domain.arithmetic.DataSourceConfigParam;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * @Description: 数据源管理工具类
 * @Author: wenyongyuan
 * @Date: 2025/7/25
 **/
@Component
@ConfigurationProperties(prefix = "datasource.config")
@Slf4j
@Data
public class DataSourceConfigClient {

    private String url;


    /**
     * 添加数据源
     *
     * @param param
     * @return
     */
    public Long addDataSourceConfig(DataSourceConfigParam param) {
        log.warn("添加数据源配置：{}", param);
        String baseUrl = url + "/datasource";
        JSONObject reqParam = new JSONObject();
        reqParam.put("name", param.getName());
        reqParam.put("type", param.getType());
        reqParam.put("host", param.getHost());
        reqParam.put("port", param.getPort());
        reqParam.put("user_name", param.getUserName());
        reqParam.put("password", param.getPassword());
        reqParam.put("db", param.getDb());
        reqParam.put("description", param.getDescription());
        log.info("添加数据源配置,url:【{}】,参数：【{}】", baseUrl, reqParam);
        String s = HttpClientService.doPostJson(baseUrl, new HashMap<>(), reqParam.toString());
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("创建数据源失败,参数：【{}】,异常：【{}】", baseUrl, s);
            throw new RuntimeException("创建数据源失败，" + resultObj.getString("error"));
        }
        return resultObj.getLong("data");
    }

    /**
     * 更新数据源
     *
     * @param param
     * @return
     */
    public boolean updateDataSourceConfig(DataSourceConfigParam param) {
        log.warn("添加数据源配置：{}", param);
        String baseUrl = url + "/datasource";
        JSONObject reqParam = new JSONObject();
        reqParam.put("id", param.getId());
        reqParam.put("name", param.getName());
        reqParam.put("type", param.getType());
        reqParam.put("host", param.getHost());
        reqParam.put("port", param.getPort());
        reqParam.put("user_name", param.getUserName());
        reqParam.put("password", param.getPassword());
        reqParam.put("db", param.getDb());
        reqParam.put("description", param.getDescription());
        log.info("更新数据源配置,url:【{}】,参数：【{}】", baseUrl, reqParam);
        String s = HttpClientService.doPutJson(baseUrl, new HashMap<>(), reqParam.toString());
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("更新数据源失败,参数：【{}】,异常：【{}】", baseUrl, s);
            throw new RuntimeException("更新数据源失败，" + resultObj.getString("error"));
        }
        return resultObj.getBoolean("data");
    }

    /**
     * 删除数据源
     *
     * @param id
     * @return
     */
    public boolean deleteDataSourceConfig(Long id) {
        log.warn("删除数据源配置：{}", id);
        String reqUrl = url + "/datasource/" + id;
        log.info("更新数据源配置,url:【{}】", reqUrl);
        String s = HttpClientService.doDelete(reqUrl, new HashMap<>(), null);
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("删除数据源失败,参数：【{}】,异常：【{}】", reqUrl, s);
            throw new RuntimeException("删除数据源失败，" + resultObj.getString("error"));
        }
        return resultObj.getBoolean("data");
    }


    /**
     * 获取数据源列表
     *
     * @return
     */
    public List<DataSourceConfig> getDataSourceConfigList() {
        String reqUrl = url + "/ls-datasource";
        log.info("获取数据源配置,url:【{}】", reqUrl);
        String s = HttpClientService.doGet(reqUrl, new HashMap<>(), 5000);
        if (StringUtils.isBlank(s)) {
            log.warn("获取数据源配置失败,参数：【{}】,异常：【{}】", reqUrl, s);
            return new ArrayList<>();
        }
        JSONObject resultObj = JSONObject.parseObject(s);
        Integer code = resultObj.getInteger("code");
        if (code != 0) {
            log.warn("获取数据源配置失败,参数：【{}】,异常：【{}】", reqUrl, s);
            throw new RuntimeException("获取数据源配置失败，" + resultObj.getString("error"));
        }
        JSONArray jsonArray = resultObj.getJSONArray("data");
        if (null == jsonArray) {
            return new ArrayList<>();
        }
        return JSONArray.parseArray(jsonArray.toString(), DataSourceConfig.class);
    }


}
