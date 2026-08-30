package com.nxin.chatbot.label.service;

import com.nxin.chatbot.label.domain.LabelFeedback;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.label.vo.CategoryParamDetailVo;
import com.nxin.chatbot.label.vo.FeedbackParamDetailVo;
import com.nxin.chatbot.label.vo.LabelDetailVo;
import com.nxin.common.entity.SysResult;

public interface LabelService {

    /**
     * 查询全部类别(每个类别可设置5个分类，4个自定义+其他 不够5个时 填充空串 方便后台展示)
     * @param systemId
     * @return
     */
    SysResult<?> selectAllWithFill(String systemId);


    /**
     * 更新类别
     * @param labelParamDetailVo
     * @return
     */
    SysResult<?> updateAll(CategoryParamDetailVo labelParamDetailVo, Long userId);


    /**
     * 通过parentId查询所有类别
     * @param parentId
     * @return
     */
    SysResult<?> findSecondCategoryByParentId(Long parentId);


    /**
     * 新增标签
     * @param labelFeedback
     * @param userId
     * @return
     */
    SysResult<?> insertFeedback(LabelFeedback labelFeedback, Long userId);


    /**
     * 查询label集合
     * @param systemId
     * @return
     */
    SysResult<?> findLabelList(String systemId, LabelDetailVo labelDetailVo);


    /**
     * 查询label详情
     * @param systemId
     * @return
     */
    LabelDetailVo findLabelInfo(String systemId, Long labelId);
    /**
     * 更新标签
     * @param labelFeedback
     * @param userId
     * @return
     */
    SysResult<?> updateFeedback(LabelFeedback labelFeedback, Long userId);


    /***
     * 分页获取用户反馈列表
     * @param userId
     * @param userFeedback
     * @return
     */
    SysResult<?> findUserFeedbackPageList(Long userId, UserFeedback userFeedback);


    /**
     * 根据categoryId查询所有类别
     * @param categoryId
     * @param systemId
     * @return
     */
    SysResult<?> findPortalCategoryListByType(Long categoryId, String systemId);


    /**
     * 新增用户反馈
     * @param feedbackParamDetailVo
     * @return
     */
    SysResult<?> addUserFeedback(FeedbackParamDetailVo feedbackParamDetailVo);
}
