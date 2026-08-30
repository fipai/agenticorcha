package com.nxin.chatbot.digital.service;


import com.nxin.chatbot.digital.domain.SkillDetailDTO;
import com.nxin.chatbot.digital.domain.SkillClassifyAttribute;
import com.nxin.chatbot.digital.domain.SkillDetail;

import java.util.List;

/**
 * skill 分类
 */
public interface SkillClassifyService {

    /**
     * 填充skill detaill classify
     * @param list
     */
   void assembleSkillClassify(List<SkillDetailDTO> list);


    /**
     *  更新技能分类
     * @param skillDetail
     * @param boId
     */
    void  updateSkillClassify(SkillDetail skillDetail, Long boId);


    /**
     * 删除分类属性
     * @param detailId
     * @return
     */
    int deleteByDetailId(Long detailId);


    /**
     * 通过detailId查询
     * @param detailId
     * @return
     */
    List<SkillClassifyAttribute> selectByDetailId(Long detailId);


}
