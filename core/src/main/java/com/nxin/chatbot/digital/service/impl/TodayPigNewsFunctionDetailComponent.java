package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.DsjService;
import com.nxin.chatbot.common.utils.DPUtils;
import com.nxin.chatbot.common.utils.MD5;
import com.nxin.chatbot.common.utils.business.FunctionUtils;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.common.utils.DateUtils;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * 管理：数字人functions
 *
 * @author slj
 * @date 2023/10/12 14:30
 **/
@Component
public class TodayPigNewsFunctionDetailComponent {
    private static final Logger logger = LoggerFactory.getLogger(TodayPigNewsFunctionDetailComponent.class);

    @Resource
    private DsjService dsjService;


    /**
     * 处理今日诸事data
     *
     * @param list
     * @param categoryCode
     * @return
     */
    public void handleTodayPigData(List<FunctionDetail> list, String categoryCode, String pigFarmId) {
        if (!FunctionCategoryEnum.TODAY_PIG_NEWS.getCode().equals(categoryCode)) {
            return;
        }
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        Map<String, CompletableFuture<Void>> futures = new HashMap<>();
        for (FunctionDetail functionDetail : list) {
            String code = functionDetail.getCode();
            if ("market_today_pig_news".equals(code)) {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> FunctionUtils.getMarketData(functionDetail));
                futures.put(code, future);
            }
            if ("alarm_today_pig_news".equals(code) && StringUtils.isNotBlank(pigFarmId)) {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> getAlarm(functionDetail, pigFarmId));
                futures.put(code, future);
            }
            if ("production_today_pig_news".equals(code) &&  StringUtils.isNotBlank(pigFarmId)) {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> getProductionData(functionDetail, pigFarmId));
                futures.put(code, future);
            }
            if ("epidemic_today_pig_news".equals(code) && StringUtils.isNotBlank(pigFarmId)) {
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> getEpidemicData(functionDetail, pigFarmId));
                futures.put(code, future);
            }
        }
        try {
            for (CompletableFuture<Void> value : futures.values()) {
                value.get();
            }
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }


    /**
     * 日报
     *
     * @param pigFarmId
     */
    public void getProductionData(FunctionDetail functionDetail, String pigFarmId) {
        try {
            String yesterday = DateUtils.minusDays(1, DateUtils.YYYY_MM_DD);
            String dayReportSign = getDayReportSign(pigFarmId, yesterday);
            // 日报  https://apiqlw.t.nxin.com/z/message/MessageReport/DayReport?pigFarmID=${obj.pigFarmID}&date=${obj.date}&sign=${obj.sign}
            String url = String.format("https://apiqlw.nxin.com/z/reportpig/ProductReport/DayReport?pigFarmID=%s&date=%s&sign=%s", pigFarmId, yesterday, dayReportSign);
            String data = HttpClientService.doGet(url, new HashMap<>());
            JSONObject jsonObject = JSONObject.parseObject(data);
            Integer code = jsonObject.getInteger("code");
            if (code == 0) {
                StringBuilder msgBuilder = new StringBuilder();
                msgBuilder.append("当前");
                JSONObject reportData = jsonObject.getJSONObject("data");
                if (null == reportData) {
                    logger.warn("获取今日生产数据失败，pigFarmId：{}，yesterday：{}，data：{}", pigFarmId, yesterday, data);
                    return;
                }
                // 存栏
                int sowPigCount = reportData.getIntValue("sowPigCount");
                msgBuilder.append("母猪存栏").append(sowPigCount).append("头").append("，");
                int sowDeathCount = reportData.getIntValue("sowDeathCount");
                msgBuilder.append("死亡").append(sowDeathCount).append("头").append("，");
                int sowEliminateCount = reportData.getIntValue("sowEliminateCount");
                msgBuilder.append("淘汰").append(sowEliminateCount).append("头").append("；");

                msgBuilder.append("公猪存栏").append(reportData.getIntValue("boarPigCount")).append("头").append("，");
                msgBuilder.append("死亡").append(reportData.getIntValue("boarDeathCount")).append("头").append("，");
                msgBuilder.append("淘汰").append(reportData.getIntValue("boarEliminateCount")).append("头").append("；");

                msgBuilder.append("后备存栏").append(reportData.getIntValue("hbPigCount")).append("头").append("，");
                msgBuilder.append("死亡").append(reportData.getIntValue("hbDeathCount")).append("头").append("，");
                msgBuilder.append("转种猪").append(reportData.getIntValue("hbTrunPigCount")).append("头").append("；");


                msgBuilder.append("后备存栏").append(reportData.getIntValue("hbPigCount")).append("头").append("，");
                msgBuilder.append("死亡").append(reportData.getIntValue("hbDeathCount")).append("头").append("，");
                msgBuilder.append("转种猪").append(reportData.getIntValue("hbTrunPigCount")).append("头").append("；");

                msgBuilder.append("肥猪存栏").append(reportData.getIntValue("fatPigCount")).append("头").append("，");
                msgBuilder.append("死亡").append(reportData.getIntValue("fatDeathCount")).append("头").append("；");


                // 生产
                msgBuilder.append("配种").append(reportData.getIntValue("breedingCount")).append("头").append("，");
                msgBuilder.append("妊检异常").append(reportData.getIntValue("rjycCount")).append("头").append("，");
                msgBuilder.append("其中返情").append(reportData.getIntValue("fqCount")).append("头").append("，");
                msgBuilder.append("妊检阴性").append(reportData.getIntValue("rjyxCount")).append("头").append("，");
                msgBuilder.append("流产").append(reportData.getIntValue("lcCount")).append("头").append("，");
                msgBuilder.append("空胎").append(reportData.getIntValue("rjycCount")).append("头").append("；");

                msgBuilder.append("分娩").append(reportData.getIntValue("farrowingCount")).append("窝").append("，");
                msgBuilder.append("总产仔").append(reportData.getIntValue("farrowingPigCount")).append("头").append("，");
                msgBuilder.append("健仔").append(reportData.getIntValue("farrowingHealthPigCount")).append("头").append("，");
                msgBuilder.append("其他").append(reportData.getIntValue("farrowingOtherPigCount")).append("头").append("；");

                msgBuilder.append("断奶").append(reportData.getIntValue("weaningCount")).append("窝").append("，");
                msgBuilder.append("断奶仔猪").append(reportData.getIntValue("weaningPigCount")).append("头").append("，");
                msgBuilder.append("断奶窝均重").append(reportData.getDouble("avgWeaningWeight")).append("kg/窝").append("，");
                msgBuilder.append("个体均重").append(reportData.getDouble("avgWeaningWeight_Every")).append("kg").append("；");
                functionDetail.setDescription(msgBuilder.toString());
                return;
            }
            functionDetail.setDescription("获取生产数据失败，请稍后重试！");
            logger.error("查询猪场：[{}]日报异常", pigFarmId);
        } catch (RuntimeException e) {
            logger.error("getProductionData() error, pigFarmId:[{}]", pigFarmId, e);
            functionDetail.setDescription("获取生产数据失败，请稍后重试！");
        }
    }

    /**
     * 疫情
     *
     * @param pigFarmId
     * @return
     */
    private void getEpidemicData(FunctionDetail functionDetail, String pigFarmId) {
        try {
            JSONObject pigFarmAddress = dsjService.getPigFarmAddress(pigFarmId);
            String cprovince = pigFarmAddress.getString("cprovince");
            JSONArray list_all = DPUtils.get_aigcbasic_pighealth_widthdata_list_all(cprovince);
            if (CollectionUtils.isEmpty(list_all)) {
                functionDetail.setDescription("今日猪场无疫情信息，请维持设备状态良好。");
                return;
            }
            StringBuilder descBuilder = new StringBuilder();
            JSONObject firstItem = list_all.getJSONObject(0);
            String date = firstItem.getString("dataDate");
            String dateResult = DateUtils.convertDateFormat(date, DateUtils.YYYY_MM_DD, DateUtils.CHINESE_YYYYMMDD);
            descBuilder.append("截至").append(dateResult).append("，").append(cprovince).append("的猪病发病指数如下：");
            for (Object o : list_all) {
                JSONObject item = JSONObject.parseObject(o.toString());
                descBuilder.append(item.getString("indexName")).append("：").append(item.getString("indexValue")).append(" ");
            }
            functionDetail.setDescription(descBuilder.toString());
        } catch (RuntimeException e) {
            logger.error("getEpidemicData() error pigFarmId:[{}]", pigFarmId, e);
            functionDetail.setDescription("获取今日猪场疫情信息失败，稍后重试！");
        }
    }


    private void getAlarm(FunctionDetail functionDetail, String pigFarmId) {
        try {
            JSONArray data = dsjService.getPigAlarmTotalOfIOT(pigFarmId);
            if (data.isEmpty()) {
                functionDetail.setDescription("今日猪场无预警信息，请维持设备状态良好。");
                return;
            }
            StringBuilder msg = new StringBuilder();
            msg.append("本期发现");
            for (Object datum : data) {
                JSONObject item = JSONObject.parseObject(datum.toString());
                msg.append(item.getString("warningTypeName")).append(":").append(item.getLongValue("warningCount")).append("次").append("；");
            }
            functionDetail.setDescription(msg.toString());
        } catch (RuntimeException e) {
            logger.error("getAlarm() error pigFarmId:[{}]", pigFarmId,  e);
            functionDetail.setDescription("获取预警信息失败，请稍后重试。");
        }
    }


    public static String getDayReportSign(String pigFarmId, String date) {
        //日报加密前字符串值:pigfarmID值 + date值 + zqwwx
        String salt = "zqwwx";
        return MD5.encryption(pigFarmId + date + salt);
    }


}
