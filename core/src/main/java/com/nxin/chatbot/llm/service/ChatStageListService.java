package com.nxin.chatbot.llm.service;

import com.nxin.chatbot.digital.domain.StageHistoryParam;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
import com.nxin.chatbot.llm.domain.ChatStageList;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface ChatStageListService {


    /**
     * 分页查询
     * @param stageHistoryParam 分页参数
     * @return  SysResult
     */
    SysResult<?> queryPageList(StageHistoryParam stageHistoryParam);

    /**
     * 查询列表
     * @param stageHistoryParam
     * @return
     */
    List<ChatStageList> queryDetailList(StageHistoryParam stageHistoryParam);


    /**
     * 查询详情
     * @param id id
     * @return 详情
     */
    SysResult<?> queryDetail(Long id);


    /**
     * 删除无效数据
     */
    void deleteOutOfDateData();


    /**
     * 查询prompt详情
     * @param id id
     * @return 详情
     */
    SysResult<?> queryPromptDetail(ChatStageDetail detail);


}
