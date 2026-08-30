package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.HashMap;

/**
 * @Description: dp.nxin.com
 * @Author: wenyongyuan
 * @Date: 2024/7/26
 **/
@Slf4j
public class DPUtils {


    // 查询猪病主题宽表所有指标 (名称和df保持一致)
    public static JSONArray get_aigcbasic_pighealth_widthdata_list_all(String areaName) {
        try {
            if (StringUtils.isBlank(areaName)){
                log.warn("查询今日诸事中的疫情，areaName为空，设置默认值北京");
                areaName = "北京";
            }
            String url = "http://dp.nxin.com/indexMiddlePlatform/themeDataAllIndexByName?period=1&dataId=57&themeId=13&catalogId=105&bCore=0&area_name=" + areaName;
            String s = HttpClientService.doGet(url, new HashMap<>());
            JSONObject resultObj = JSONObject.parseObject(s);
            int code = resultObj.getIntValue("code");
            if (code == 0) {
                return resultObj.getJSONArray("data");
            }
        } catch (RuntimeException e) {
            log.error("询今日诸事中的疫情异常", e);
        }
        return new JSONArray();
    }
}
