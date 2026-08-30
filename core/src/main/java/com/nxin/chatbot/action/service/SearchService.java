package com.nxin.chatbot.action.service;

import com.nxin.chatbot.action.vo.SearchParams;
import com.nxin.common.entity.SysResult;

import java.util.Map;

public interface SearchService {


    /**
     * 综合查询
     * @param searchParams 综合查询参数
     * @return 综合查询结果
     */
    SysResult<?> conjunctionSearch(SearchParams searchParams);


    /**
     * item rule search
     * @param paramMap 参数
     * @return item rule search result
     */
    SysResult<?> itemRuleSearch(Map<String, Object> paramMap);


    /**
     * item rule search
     * @param paramMap 参数
     * @return item rule search result
     */
    SysResult<?> itemRuleSearchV2(Map<String, Object> paramMap);
}
