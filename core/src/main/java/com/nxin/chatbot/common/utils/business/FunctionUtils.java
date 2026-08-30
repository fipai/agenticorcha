package com.nxin.chatbot.common.utils.business;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;

/**
 * @Description: 功能工具类
 * @Author: wenyongyuan
 * @Date: 2024/7/25
 **/
public class FunctionUtils {

    private static final Logger logger =  LoggerFactory.getLogger(FunctionUtils.class);

    /**
     * 获取行情数据
     * @return
     */
    public static void getMarketData(FunctionDetail functionDetail) {
        long reqId = 0;
        String url = null;
        String response = null;
        try {
            reqId = System.currentTimeMillis();
            url = "https://open.nxin.com/api/nxin.hqb.dailyPigEvaluationResult.list/2.0?page_num=0&page_size=1";
            response = HttpClientService.doGet(url, new HashMap<>());
            long endTime = System.currentTimeMillis();
            logger.info("[获取行情数据成功,reqId:[{}],response:[{}], time:[{}]]", reqId, reqId, endTime - reqId);
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                JSONArray jsonArray = jsonObject.getJSONObject("data").getJSONArray("list");
                if (!jsonArray.isEmpty()) {
                    String content = jsonArray.getJSONObject(0).getString("content");
                    functionDetail.setDescription(cleanHtml(content));
                    return ;
                }
                functionDetail.setDescription("暂无行情数据，请稍后再试！");
                return;
            }
            functionDetail.setDescription("获取行情数据失败，请稍后试！");
        } catch (RuntimeException e) {
            logger.error("getMarketData() error ", e);
            functionDetail.setDescription("获取行情数据失败，请稍后试！");
        }
        logger.error("[获取行情数据异常, req:[{}], url:[{}]], response:[{}]", reqId, url, response);
    }

    public static String cleanHtml(String html) {
        Document doc = Jsoup.parse(html);
        return doc.text();
    }
}
