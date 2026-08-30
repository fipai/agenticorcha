package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.action.enums.ChatReply;
import com.nxin.chatbot.action.service.SearchService;
import com.nxin.chatbot.action.vo.SearchParams;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import org.springframework.util.CollectionUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 搜索服务
 *
 * @author slj
 * @date 2023/08/10 09:12
 **/
@Service
public class SearchServiceImpl implements SearchService {

    private static final Logger logger = LoggerFactory.getLogger(SearchServiceImpl.class);
    /**
     * search 域名
     */
    private static final String SEARCH_DOMAIN = ConfigService.getAppConfig().getProperty("search.domain", null);

    @Resource
    private DigitalHumanService digitalHumanService;

    @Override
    public SysResult<?> conjunctionSearch(SearchParams searchParams) {
        if (StringUtils.isBlank(searchParams.getKeyword())) {
            return SysResult.fail("keyword 不能为空");
        }
        Long boId = searchParams.getBoId();
        HashMap<String, String> headers = new HashMap<>();
        if (boId != null) {
            headers.put("userId", boId.toString());
        }else if (StringUtils.isNotBlank(searchParams.getUserId())){
            headers.put("userId", searchParams.getUserId());
        }
        HashMap<String, String> pd = new HashMap<>();
        pd.put("rule", "2");
        pd.put("keyword", searchParams.getKeyword());
        Long orgId = searchParams.getOrgId();
        if (orgId != null) {
            pd.put("orgId", orgId.toString());
        } else if (StringUtils.isNotBlank(searchParams.getEnterpriseId())) {
            pd.put("orgId", searchParams.getEnterpriseId());
        }
        Long accountId = searchParams.getIndexId(1);
        if (0L!= accountId) {
            DigitalHuman digitalHuman = digitalHumanService.getDigitalHumanCacheByAccountId(accountId);
            if (null != digitalHuman) {
                pd.put("rule", digitalHuman.getSearchRule().toString());
            }
        }
        String url = SEARCH_DOMAIN + "/search/conjunctionSearch";
//        String url = "https://search.nxin.com/search/conjunctionSearch";
        logger.info("【搜索参数】：{}",pd);
        String response = HttpClientService.doPostForm(url, headers, pd, StandardCharsets.UTF_8);
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                //判断返回结果定制返回内容
                if (handleReplyChatMessageBySearchData(jsonObject)) {
                    return SysResult.success(ChatReply.SEARCH_FOUND.getReplyText(), JSONObject.parseObject(jsonObject.getString(Constants.DATA)));
                } else {
                    return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
                }
            }
            else {
                logger.error("【规则搜索-接口异常】，url:【{}】, headers:【{}】,pd:【{}】,response:{}", url, headers, pd, jsonObject);
                return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
            }
        }
        else {
            logger.error("【综合查询-接口异常】，url:【{}】, headers:【{}】,pd:【{}】", url, headers, pd);
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
    }

    @Override
    public SysResult<?> itemRuleSearch(Map<String, Object> paramMap){
        SysResult sysResult = reqItemSearch(paramMap);
        if (sysResult.isFail()){
            return sysResult;
        }
        Object response = sysResult.getData();
        JSONObject jsonObject = JSON.parseObject(response.toString());
        if (0 == jsonObject.getIntValue(Constants.CODE)) {
            //判断返回结果定制返回内容
            if (handleReplyChatMessageOfItemRuleSearch(jsonObject)) {
                return SysResult.success(ChatReply.SEARCH_FOUND.getReplyText(), JSONObject.parseObject(jsonObject.getString(Constants.DATA)));
            } else {
                return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
            }
        }
        else {
            logger.error("【规则搜索-接口异常】，paramMap:【{}】, response:{}", paramMap.toString(), jsonObject);
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
    }

    @Override
    public SysResult<?> itemRuleSearchV2(Map<String, Object> paramMap){
        SysResult sysResult = reqItemSearch(paramMap);
        if (sysResult.isFail()){
            return sysResult;
        }
        Object response = sysResult.getData();
        JSONObject jsonObject = JSON.parseObject(response.toString());
        if (0 == jsonObject.getIntValue(Constants.CODE)) {
            // 多次结构只返回data中的内容 便于大模型使用
            if (jsonObject.containsKey(Constants.DATA)) {
                JSONArray data = jsonObject.getJSONObject(Constants.DATA).getJSONArray(Constants.DATA);
                return SysResult.success(ChatReply.SEARCH_FOUND.getReplyText(), data);
            } else {
                return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
            }
        } else {
            logger.error("【规则搜索-接口异常】，paramMap:【{}】 response:{}", paramMap.toString(), jsonObject);
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
    }

    private SysResult reqItemSearch(Map<String, Object> paramMap){
        if (CollectionUtils.isEmpty(paramMap)) {
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
        Object userIdObj = paramMap.get("userId");
        Object keywordObj = paramMap.get("keyword");
        if (null == keywordObj) {
            return SysResult.fail("请输入关键字！");
        }
        Object enterpriseIdObj = paramMap.get("enterpriseId");
        if (null == enterpriseIdObj) {
            return SysResult.fail("没有找到企业信息！");
        }
        Object ruleObj = paramMap.get("rule");
        if (null == ruleObj) {
            return SysResult.fail("没有找到该规则！");
        }
        int pageIndex = 1;
        int pageSize = 10;
        Object pageIndexObj = paramMap.get("pageIndex");
        if (pageIndexObj != null) {
            pageIndex = Integer.parseInt(pageIndexObj.toString());
        }
        Object pageSizeObj = paramMap.get("pageSize");
        if (pageSizeObj != null) {
            pageSize = Integer.parseInt(pageSizeObj.toString());
        }
        HashMap<String, String> headers = new HashMap<>();
        if (userIdObj != null) {
            String userId = userIdObj.toString();
            headers.put("userId", userId);
        }
        JSONObject param = new JSONObject();
        param.put("keyword", keywordObj.toString());
        param.put("rule", Integer.valueOf(ruleObj.toString()));
        JSONObject ctx = new JSONObject();
        ctx.put("orgId", enterpriseIdObj.toString());
        param.put("ctx", ctx);
        param.put("pageIndex", pageIndex);
        param.put("pageSize", pageSize);
        String url = SEARCH_DOMAIN + "/search/queryByRuleItem";
//        String url = "https://search.nxin.com/search/queryByRuleItem";
        logger.info("【搜索参数】：{}",param);
        String response = HttpClientService.doPostJson(url, headers, param.toString(), 5000);
        if (null == response){
            logger.error("【规则搜索-接口异常】，url:【{}】, headers:【{}】,pd:【{}】", url, headers, param);
            return SysResult.fail(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
        return SysResult.success("请求成功",response);
    }


    /**
     * 组织返回聊天信息
     *
     * @param sd 搜索到的数据
     * @return 聊天信息
     */
    private boolean handleReplyChatMessageBySearchData(JSONObject sd) {
        if (sd.containsKey(Constants.DATA)) {
            JSONObject data = sd.getJSONObject(Constants.DATA);
            if (data.size() > 0) {
                for (String key : data.keySet()) {
                    logger.debug("Key: {}, Value: {}", key, data.get(key));
                    if (data.getJSONObject(key).getIntValue("total") > 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean handleReplyChatMessageOfItemRuleSearch(JSONObject sd) {
        if (sd.containsKey(Constants.DATA)) {
            JSONObject data = sd.getJSONObject(Constants.DATA);
            JSONArray jsonArray = data.getJSONArray(Constants.DATA);
            if (jsonArray.isEmpty()){
                return false;
            }
            return true;
        }
        return false;
    }
}
