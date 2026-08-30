package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.ZxzParams;
import com.nxin.chatbot.action.service.DsjService;
import com.nxin.chatbot.action.service.ZxzService;
import com.nxin.chatbot.common.utils.ZxzUtils;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;

/**
 * @Description: 猪小智service
 * @Author: wenyongyuan
 * @Date: 2024/8/1
 **/
@Service
@Slf4j
public class ZxzServiceImpl implements ZxzService {

    @Resource
    private Executor asyncServiceExecutor;

    @Resource
    private DsjService dsjService;
    @Override
    public SysResult<?> getExceptionPerson(ZxzParams zxzParams) {
        String pigFarmId = zxzParams.getPigFarmId();
        String exceptionKeywords = zxzParams.getExceptionKeywords();
        String enterpriseId = zxzParams.getEnterpriseId();
        JSONArray exceptionDetailByTypeName = dsjService.getExceptionDetailByTypeName(pigFarmId, exceptionKeywords);
        List<JSONObject> result = new ArrayList<>();
        if (exceptionDetailByTypeName.isEmpty()){
            log.warn("查询的预警详情为空，pigFarmId:[{}], exceptionKeywords:[{}]",pigFarmId, exceptionKeywords);
            return SysResult.fail("当前猪场暂未查询到该异常信息。");
        }
        List<CompletableFuture<JSONObject>> futureArrayList = new ArrayList<>();
        for (Object o : exceptionDetailByTypeName) {
            JSONObject itemObj = JSONObject.parseObject(o.toString());
            String warningCode = itemObj.getString("warningCode");
            futureArrayList.add(CompletableFuture.supplyAsync(() -> ZxzUtils.getPersonWarningTaskList(warningCode, enterpriseId), asyncServiceExecutor));
        }
        CompletableFuture<Void> allFutures = CompletableFuture.allOf(futureArrayList.toArray(new CompletableFuture[0]));
        try {
            allFutures.get();
            handleDesc(futureArrayList, result);
        } catch (InterruptedException | ExecutionException e) {
          log.error("allFutures() error", e);
           return SysResult.fail("当前猪场暂未查询到该异常信息。");
        }
        return SysResult.success(result);
    }


    @Override
    public SysResult<?> saveWarningTask(ZxzParams zxzParams) {
        String warningName = zxzParams.getWarningName();
        String userId = zxzParams.getUserId();
        String pigFarmId = zxzParams.getPigFarmId();
        String enterpriseId = zxzParams.getEnterpriseId();
        String seedFieldId = zxzParams.getSeedFieldId();
        String taskDescription = zxzParams.getTaskDescription();
        try {
            // 先根据name获取code
            JSONArray exceptionDetailByTypeName = dsjService.getExceptionDetailByTypeName(pigFarmId, warningName);
            if (exceptionDetailByTypeName.isEmpty()){
                log.warn("查询的预警详情为空，pigFarmId:[{}], warningName:[{}]",pigFarmId, warningName);
                return SysResult.fail("当前猪场暂未查询到该异常信息。");
            }
            // 避免数智猪场没有权限 写死1597974（刘宗宁）
            if (ZxzUtils.PIG_FARM_ID_OF_SZ.equals(pigFarmId)){
               userId = ZxzUtils.USER_ID_OF_SZ;
            }
            List<JSONObject> resultList = new ArrayList<>();
            JSONObject fieldPrincipals = ZxzUtils.getFieldPrincipals(userId, enterpriseId, seedFieldId, pigFarmId);
            String name = fieldPrincipals.getString("fieldPrincipalName");
            String id = fieldPrincipals.getString("fieldPrincipalId");
            if (StringUtils.isBlank(name) || StringUtils.isBlank(id)){
                log.warn("负责人为空，name:[{}], id:[{}], params:[{}]", name,id, zxzParams);
                JSONObject jsonObject = new JSONObject();
                jsonObject.put("operateResult", "暂未查询到对应的负责人！");
                resultList.add(jsonObject);
                return SysResult.success(resultList);
            }
            for (Object exceptionItem : exceptionDetailByTypeName) {
                JSONObject exceptionObj = JSONObject.parseObject(exceptionItem.toString());
                String warningCode = exceptionObj.getString("warningCode");
                JSONObject jsonObject = ZxzUtils.saveWarnTask(warningCode, id, name, taskDescription);
                resultList.add(jsonObject);
            }
            return SysResult.success(resultList);
        } catch (URISyntaxException e) {
            log.error("saveWarningTask() error ", e);
            return SysResult.fail("配发任务失败！");
        }
    }

    @Override
    public SysResult getFieldPrincipals(ZxzParams zxzParams){
        JSONArray resultArr = null;
        try {
            resultArr = new JSONArray();
            JSONObject fieldPrincipals = ZxzUtils.getFieldPrincipals(zxzParams.getUserId(), zxzParams.getEnterpriseId(), zxzParams.getSeedFieldId(), zxzParams.getPigFarmId());
            resultArr.add(fieldPrincipals);
        } catch (URISyntaxException e) {
            log.error("getFieldPrincipals() 异常", e);
        }
        return SysResult.success(resultArr);
    }

    private static void handleDesc(List<CompletableFuture<JSONObject>> futureArrayList, List<JSONObject> resultList) throws InterruptedException, ExecutionException {
        for (CompletableFuture<JSONObject> future : futureArrayList) {
            JSONObject descObj = new JSONObject();
            JSONObject jsonObject = future.get();
            String warningCode = jsonObject.getString("warningCode");
            descObj.put("warningCode", warningCode);
            String names = jsonObject.getString("names");
            if (StringUtils.isBlank(names)){
                continue;
            }
            descObj.put("name", names);
            String ids = jsonObject.getString("ids");
            if (StringUtils.isNotBlank(ids)){
                descObj.put("employeeIds", ids);
            }
            resultList.add(descObj);
        }
    }



}
