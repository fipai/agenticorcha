package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.GatewayService;
import com.nxin.chatbot.action.vo.GatewayQueryParam;
import com.nxin.chatbot.action.vo.UserQueryParamRecord;
import com.nxin.chatbot.action.vo.WorkTaskParamRecord;
import com.nxin.chatbot.common.utils.MD5;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.hc.core5.net.URIBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * @Description: 网关
 * @Author: wenyongyuan
 * @Date: 2025/8/19
 **/
@Service
@Slf4j
public class GatewayServiceImpl implements GatewayService {

    @Value("${gateway.domain:http://127.0.0.1}")
    private String gatewayDomain;
    @Value("${gateway.secret:dev}")
    private String gatewaySecret;

    /**
     * {
     * "date":"2025-08-19",
     * "pres":"886.3 hPa",
     * "tmp":{
     * "min":"14",
     * "max":"24"
     * },
     * "cond":{
     * "img_d":"http://app1.showapi.com/weather/icon/day/07.png",
     * "txt_n":"晴",
     * "code_n":"00",
     * "img_n":"http://app1.showapi.com/weather/icon/night/00.png",
     * "code_d":"07",
     * "txt_d":"小雨"
     * },
     * "wind":{
     * "sc":"",
     * "spd":"10.8~13.8m/s",
     * "deg":"5-6级",
     * "dir":"西北风"
     * }            * 			}
     *
     * @param gatewayQueryParam
     * @return
     */
    @Override
    public SysResult getWeatherByName(GatewayQueryParam gatewayQueryParam) {
        String url = String.format("http://open.i.nxin.com/inner/api/nxin.tlw.weather.forecast/2.0?open_req_src=%s&system_id=103&query_type=4&county_name=%s", Constants.PROJECT_NAME, gatewayQueryParam.getCountyName());
        String s = HttpClientService.doGet(url, new HashMap<>());
        if (StringUtils.isBlank(s)) {
            log.warn("查询天气失败，url：{}", url);
            return SysResult.fail("查询失败");
        }
        List<JSONObject> result = new ArrayList<>();
        JSONObject dataObj = JSONObject.parseObject(s).getJSONObject("data");
        JSONArray dailyForecastObj = dataObj.getJSONArray("daily_forecast");

        for (Object o : dailyForecastObj) {
            JSONObject resultObj = new JSONObject();
            JSONObject itemObj = JSONObject.parseObject(o.toString());
            // 日期
            resultObj.put("date", itemObj.getString("date"));
            // 气压
            resultObj.put("pres", itemObj.getString("pres"));
            JSONObject tmpObj = itemObj.getJSONObject("tmp");
            // 温度
            resultObj.put("min_tmp", tmpObj.getString("min"));
            resultObj.put("max_tmp", tmpObj.getString("max"));
            // 天气
            JSONObject condObj = itemObj.getJSONObject("cond");
            resultObj.put("img_d", condObj.getString("img_d"));
            resultObj.put("code_d", condObj.getString("code_d"));
            resultObj.put("txt_d", condObj.getString("txt_d"));
            resultObj.put("txt_n", condObj.getString("txt_n"));
            resultObj.put("code_n", condObj.getString("code_n"));
            resultObj.put("img_n", condObj.getString("img_n"));
            // 风力
            JSONObject windObj = itemObj.getJSONObject("wind");
            resultObj.put("sc", windObj.getString("sc"));
            resultObj.put("spd", windObj.getString("spd"));
            resultObj.put("deg", windObj.getString("deg"));
            resultObj.put("dir", windObj.getString("dir"));
            result.add(resultObj);
        }
        return SysResult.success(result);
    }


    @Override
    public SysResult searchUser(UserQueryParamRecord userQueryParamRecord) throws URISyntaxException {
        long timestamp = System.currentTimeMillis();
        URIBuilder uriBuilder = new URIBuilder(gatewayDomain)
                .setPath("/api/nxin.usercenter.qlw.findusers/1.0")
                .addParameter("open_appId", "356")
                .addParameter("open_timestamp", String.valueOf(timestamp))
                .addParameter("open_accessToken", getAccessToken(timestamp));
        String url = uriBuilder.build().toString();
        HashMap<String, String> paramMap = new HashMap<>();
        if (StringUtils.isNotBlank(userQueryParamRecord.id())) {
            paramMap.put("id", userQueryParamRecord.id());
        }
        if (StringUtils.isNotBlank(userQueryParamRecord.cellPhone())) {
            paramMap.put("cellphone", userQueryParamRecord.cellPhone());
        }
        if (StringUtils.isNotBlank(userQueryParamRecord.loginName())) {
            paramMap.put("loginname", userQueryParamRecord.loginName());
        }
        if (StringUtils.isNotBlank(userQueryParamRecord.personName())) {
            paramMap.put("personname", userQueryParamRecord.personName());
        }

        String s = HttpClientService.doPostForm(url,  new HashMap<>(), paramMap);
        JSONObject dataObj = JSONObject.parseObject(s);
        Integer code = dataObj.getInteger("code");
        if (code != 0) {
            log.warn("查询用户失败，url：{}", url);
            return SysResult.fail(dataObj.getString("msg"));
        }
        return SysResult.success(dataObj.getJSONArray("data"));
    }


    @Override
    public String createWorkTask(WorkTaskParamRecord workTaskParamRecord, Long ownerId) {
        try {
            URIBuilder uriBuilder = new URIBuilder(gatewayDomain)
                    .setPath("/api/nxin.oaworktask.save/4.0")
                    .addParameter("ownerid", ownerId.toString());
            String url = uriBuilder.build().toString();
            String s = HttpClientService.doPostJson(url,  new HashMap<>(), JSONObject.toJSONString(workTaskParamRecord));
            JSONObject dataObj = JSONObject.parseObject(s);
            Integer code = dataObj.getInteger("code");
            if (code != 0) {
                log.warn("创建OA任务失败，url：{},paramMap:{} ", url, workTaskParamRecord);
                return null;
            }
            return dataObj.getString("data");
        } catch (URISyntaxException e) {
            log.error("创建OA任务失败，record:{} ", workTaskParamRecord, e);
            return null;
        }
    }


    private String getAccessToken(long timestamp) {
        return MD5.encryption(gatewaySecret + timestamp);
    }
}
