package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.DigestUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * @date 2019.7.11
 */
public class LatLonUtils {
    private static final String BAIDU_APP_KEY = "aPkZE7kiNwc1IG5RGBiODp5cFFfcwUvq";

    private static String ucUrl = ConfigService.getAppConfig().getProperty("uc.service.url", null);
    private static String systemId = ConfigService.getAppConfig().getProperty("cas.systemId", null);
    private static String cert = ConfigService.getAppConfig().getProperty("cas.cert", null);

    private static Logger logger = LoggerFactory.getLogger(LatLonUtils.class);

    /**
     * 通过ip查找地区
     */
    public static String getAreaByIp = "/area/get-area-by-ip";

    public static SysResult<?> getLatLonByIp(String ip) {
        Map<String, String> params = new HashMap<>(1);
        params.put("ip", ip);
        Map<String, String> headParam = new HashMap<>(3);
        String timestamp = String.valueOf(System.currentTimeMillis());
        headParam.put("timestamp", timestamp);
        headParam.put("systemId", systemId);
        headParam.put("accessToken", DigestUtils.md5Digest((cert + timestamp).getBytes()).toString());
        String resultStr = "";
        try {
            resultStr = OkHttpClientManager.postRequest(ucUrl + getAreaByIp, params, headParam, 15000);
            logger.info("通过ip查找地区路径： {}", ucUrl + getAreaByIp);
            logger.info("通过ip查找地区参数：body: {}, headParam: {}", params.toString(), headParam);
            JSONObject jsonObject = JSONObject.parseObject(resultStr);
            if (jsonObject.getString("code").equals("0")) {
                return SysResult.success(jsonObject.getJSONObject("data"));
            }
            else {
                logger.error("通过ip查找地区数据异常：{}", resultStr);
                return SysResult.fail("通过ip查找地区异常");
            }
        } catch (Exception e) {
            logger.error("通过ip查找地区数据异常：{}", e.getMessage());
            return SysResult.fail("通过ip查找地区异常");
        }
    }

    public static Object getLatLon(String ip) throws Exception {
        if (!IpUtils.JudgingIntranet(ip)) {
            ip = IpUtils.getExtranetIp();
        }
        logger.info("请求获取经纬度的IP为：" + ip);
        String data = OkHttpClientManager.getRequest("http://api.map.baidu.com/location/ip?ip=" + ip + "&ak=" + BAIDU_APP_KEY + "&coor=bd09ll", null, Constants.DEFAULT_TIMEOUT);
        JSONObject dataObj = JSONObject.parseObject(data);
        if (dataObj.getString("status").equals("0")) {
            JSONObject content = dataObj.getJSONObject("content");
            return content.getJSONObject("point");
        }
        else {
            return dataObj;
        }
    }

    public static void main(String[] args) {
        //61.184.45.81
//        示例：new latLonUtils().getLatLonByIp("61.148.18.2")
    }
}
