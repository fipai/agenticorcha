package com.nxin.chatbot.common.utils.qlw;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.dto.PigFarmUserInfo;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;


/**
 * @Description: 猪场工具类
 * @Author: wenyongyuan
 * @Date: 2023/11/15
 **/
@Slf4j
public class FarmUtils {

    /**
     * 企联网api域名
     */
    private static final String QLWAPI_DOMAIN = ConfigService.getAppConfig().getProperty("qlwapi.domain", null);
    private static final String QLWAPI_INNER_DOMAIN = ConfigService.getAppConfig().getProperty("qlwapi.inner.domain", null);

    /**
     * 查询预警不同分组的人员列表(标准版)
     * https://apiqlw.t.nxin.com/z/reportpig/WarnPrompt/Notifier?EnterpriseId=1804828
     */
    public static List<PigFarmUserInfo> selectWarnPromptNotifierOfStandard(String enterpriseId) {
        long start = System.currentTimeMillis();
        if (StringUtils.isBlank(enterpriseId)){
            log.warn("查询预警不同分组的人员列表(标注版) enterpriseId必传");
            return new ArrayList<>();
        }
        String url = String.format("%s/z/reportpig/WarnPrompt/Notifier?EnterpriseId=%s", QLWAPI_DOMAIN, enterpriseId);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        log.info("【企联网api】【标准版】预警人员列表：耗时：【{}ms】,参数：{}, response:{}", end - start, enterpriseId, response);
        List<PigFarmUserInfo> result = new ArrayList<>();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE) && jsonObject.getJSONArray(Constants.DATA).size() > 0) {
                return JSONArray.parseArray(jsonObject.getString(Constants.DATA), PigFarmUserInfo.class);
            } else {
                log.info("【结果异常】【企联网api】【标准版】预警人员列表 ：【{}】,{}",response, url);
            }
        }
        return result;
    }

    /**
     * 获取token
     * http://apiqlw.i.nxin.com/st/api/auth?user_id=0&enterprise_id=3254050&menu_id=0&open_req_src=chatboot
     */
    public static String getToken(String enterpriseId) {
        long start = System.currentTimeMillis();
        String url = String.format("%s/st/api/auth?user_id=0&enterprise_id=%s&menu_id=0&open_req_src=chatbot", QLWAPI_INNER_DOMAIN, enterpriseId);
        log.info("请求地址：【{}】", url);
        String response = HttpClientService.doGet(url, null, 5);
        long end = System.currentTimeMillis();
        log.info("【企联网api】获取token：耗时：【{}ms】,参数：{},response:[{}]", end - start, enterpriseId, response);
        JSONObject jsonObject = JSONObject.parseObject(response);
        if (null == jsonObject){
            return null;
        }
        JSONObject data = jsonObject.getJSONObject("data");
        if (data != null) {
            return data.getString("token");
        }
        return null;
    }

    /**
     * 查询预警不同分组的人员列表(集团版)
     * https://apiqlw.t.nxin.com/z/dbn/reportpig/WarnPrompt/Notifier?EnterpriseId=1955730
     */
    public static List<PigFarmUserInfo> selectWarnPromptNotifierOfPro(String enterpriseId) {
        long start = System.currentTimeMillis();
        if (StringUtils.isBlank(enterpriseId)){
            log.warn("查询预警不同分组的人员列表(集团版) enterpriseId必传");
            return new ArrayList<>();
        }
        String token = getToken(enterpriseId);
        if (StringUtils.isBlank(token)){
            log.error("获取token为空,enterpriseId:【{}】",  enterpriseId);
            return new ArrayList<>();
        }
        String url = String.format("%s/z/dbn/reportpig/WarnPrompt/Notifier?EnterpriseId=%s", QLWAPI_DOMAIN, enterpriseId);
        log.info("【Pro用户列表】获取列表请求地址：{}", url);
        HashMap<String, String> headerMap = new HashMap<>();
        headerMap.put("Authorization", "Bearer "+token);
        String response = HttpClientService.doGet(url, headerMap, 5);
        long end = System.currentTimeMillis();
        log.info("【企联网api】【集团版】预警人员列表：耗时：【{}ms】,参数：{}， response:【{}】", end - start, enterpriseId, response);
        List<PigFarmUserInfo> result = new ArrayList<>();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE) && jsonObject.getJSONArray(Constants.DATA).size() > 0) {
                return JSONArray.parseArray(jsonObject.getString(Constants.DATA), PigFarmUserInfo.class);
            } else {
                log.info("【结果异常】【企联网api】【集团版】预警人员列表 ：【{}】,{}",response, url);
            }
        }
        return result;
    }


}
