package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.enums.ChatReply;
import com.nxin.chatbot.action.service.SearchService;
import com.nxin.chatbot.action.vo.SearchParams;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

import java.util.Map;

/**
 * 搜索服务:公告、单据、任务、商品
 *
 * @author slj
 * @date 2023/08/10 09:11
 **/
@RestController
@RequestMapping("/api/search/v1/")
public class SearchController extends BaseController {

    private static Logger logger = LoggerFactory.getLogger(SearchController.class);


    @Resource
    private SearchService service;

    /**
     * 搜索引擎规则搜索接口----易友涛
     *
     *  https://open.nxin.com/api/nxin.search.conj.query/1.0
     *  https://search.nxin.com/search/conjunctionSearch
     * @param searchParams searchParams
     * @return 搜索结果
     */
    @PostMapping("conjunction/search")
    public SysResult<?> conjunctionSearch(@RequestBody SearchParams searchParams) {
        logger.info("【action-search】【{}】查询考勤数据 sender = {}", searchParams.getTs(), searchParams.toString());
        return service.conjunctionSearch(searchParams);

    }


    /**
     * item 单个搜索
     * @param request request
     * @return 搜索结果
     */
    @PostMapping("item/rule/search")
    public SysResult<?> itemRuleSearch(HttpServletRequest request) {
        Map<String, Object> paramMap;
        try {
            paramMap = getParameterRequest(request);
            logger.info("【action-search-item-rule】 查询 paramMap = {}", paramMap);
            return service.itemRuleSearch(paramMap);
        } catch (Exception e) {
            logger.error("【action-search-item-rule】 Exception", e);
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
    }

    /**
     * item 单个搜索(和v1的区别是返回数据的结构少了一层)
     * @param request request
     * @return 搜索结果
     */
    @PostMapping("item/rule/search/simpleStructure")
    public SysResult<?> itemRuleSearchV2(HttpServletRequest request) {
        Map<String, Object> paramMap;
        try {
            paramMap = getParameterRequest(request);
            logger.info("【action-search-item-rule】 查询 paramMap = {}", paramMap);
            return service.itemRuleSearchV2(paramMap);
        } catch (Exception e) {
            logger.error("【action-search-item-rule】 Exception", e);
            return SysResult.success(ChatReply.SEARCH_NOT_FOUND.getReplyText());
        }
    }



}
