package com.nxin.chatbot.label.vo;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.common.constants.Constants;
import lombok.Data;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

/**
 * @Description: 反馈param
 * @Author: wenyongyuan
 * @Date: 2023/8/11
 **/
@Data
@ToString
public class FeedbackParamDetailVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691744698000L;

    /**
     * 数字员工id
     */
    private Long humanId;

    /**
     * 数字员工名称
     */
    private String humanName;

    /**
     * 公众号id
     */
    private Long accountId;

    /**
     * 公众号名称
     */
    private String accountName;

    /**
     * 数据人角色类型：0-解答型, 1-分析型，2-规则型
     */
    private Integer roleType;

    /**
     * 数据人角色名称
     */
    private String roleTypeName;

    /**
     * 模型名称
     */
    private String modelName;

    /**
     * 问题id
     */
    private String questionId;

    /**
     * 问题内容
     */
    private String questionContent;

    /**
     * 回答id
     */
    private String answerId;

    /**
     * 回答内容
     */
    private String answerContent;

    /**
     * 分类id
     */
    private Long firstCategoryId;

    /**
     * 分类名称
     */
    private String firstCategoryName;

    /**
     * 类别id
     */
    private Long secondCategoryId;

    /**
     * 类别名称
     */
    private String secondCategoryName;

    /**
     * 标签id
     */
    private String labelId;

    /**
     * 标签名称
     */
    private String labelName;

    /**
     * 其他反馈
     */
    private String otherFeedback;

    /**
     * 创建人id
     */
    private Long createBy;

    /**
     * 创建人姓名
     */
    private String createName;


    /**
     * 选中的标签集合 逗号分隔
     */
    private String selectLabelIds;


    public UserFeedback selectivePackageUserFeedback(DigitalHuman digitalHuman, String otherFeedback,
                                                     FeedbackParamDetailVo paramDetailVo ) {
        if (null == digitalHuman) {
            throw new RuntimeException("数字人信息不能为空！");
        }
        if (StringUtils.isBlank(otherFeedback)){
            throw new RuntimeException("其他内容为空！");
        }
        // human
        UserFeedback userFeedback = new UserFeedback();
        userFeedback.setHumanId(digitalHuman.getId());
        userFeedback.setHumanName(digitalHuman.getName());
        userFeedback.setAccountId(digitalHuman.getAccountId());
        userFeedback.setAccountName(digitalHuman.getAccountName());
        userFeedback.setRoleType(Integer.valueOf(digitalHuman.getRoleType()));
        //  TODO
        userFeedback.setRoleTypeName("test");
        userFeedback.setModelName(digitalHuman.getModelName());
        // label
        userFeedback.setOtherFeedback(otherFeedback);
        String questionId = paramDetailVo.getQuestionId();
        if (StringUtils.isBlank(questionId)){
          questionId = Constants.PREFIX_OF_QUESTION_ID + UUID.randomUUID().toString().replaceAll("-","");
        }
        userFeedback.setQuestionId(questionId);
        userFeedback.setQuestionContent(paramDetailVo.getQuestionContent());
        String answerId = paramDetailVo.getAnswerId();
        if (StringUtils.isBlank(answerId)){
            answerId = Constants.PREFIX_OF_ANSWER_ID + UUID.randomUUID().toString().replaceAll("-","");
        }
        userFeedback.setAnswerId(answerId);
        userFeedback.setAnswerContent(paramDetailVo.getAnswerContent());
        if (paramDetailVo.getCreateBy() != null) {
            userFeedback.setCreateBy(paramDetailVo.getCreateBy());
        }
        if (StringUtils.isNotBlank(paramDetailVo.getCreateName())) {
            userFeedback.setCreateName(paramDetailVo.getCreateName());
        }
        return userFeedback;
    }

    public UserFeedback selectivePackageUserFeedback(DigitalHuman digitalHuman, LabelDetailVo labelDetailVo,
                                                     FeedbackParamDetailVo paramDetailVo) {
        if (null == digitalHuman) {
            throw new RuntimeException("数字人信息不能为空！");

        }
        if (null == labelDetailVo){
            throw new RuntimeException("标签信息不能为空！");
        }
        // human
        UserFeedback userFeedback = new UserFeedback();
        userFeedback.setHumanId(digitalHuman.getId());
        userFeedback.setHumanName(digitalHuman.getName());
        userFeedback.setAccountId(digitalHuman.getAccountId());
        userFeedback.setAccountName(digitalHuman.getAccountName());
        userFeedback.setRoleType(Integer.valueOf(digitalHuman.getRoleType()));
        //  TODO
        userFeedback.setRoleTypeName("test");
        userFeedback.setModelName(digitalHuman.getModelName());
        // label
        userFeedback.setFirstCategoryId(labelDetailVo.getFirstCategoryId());
        userFeedback.setFirstCategoryName(labelDetailVo.getFirstCategoryName());
        userFeedback.setSecondCategoryId(labelDetailVo.getSecondCategoryId());
        userFeedback.setSecondCategoryName(labelDetailVo.getSecondCategoryName());
        userFeedback.setLabelId(labelDetailVo.getLabelId().toString());
        userFeedback.setLabelName(labelDetailVo.getName());
        String questionId = paramDetailVo.getQuestionId();
        if (StringUtils.isBlank(questionId)){
            questionId = Constants.PREFIX_OF_QUESTION_ID + UUID.randomUUID().toString().replaceAll("-","");
        }
        userFeedback.setQuestionId(questionId);
        userFeedback.setQuestionContent(paramDetailVo.getQuestionContent());
        String answerId = paramDetailVo.getAnswerId();
        if (StringUtils.isBlank(answerId)){
            answerId = Constants.PREFIX_OF_ANSWER_ID + UUID.randomUUID().toString().replaceAll("-","");
        }
        userFeedback.setAnswerId(answerId);
        userFeedback.setAnswerContent(paramDetailVo.getAnswerContent());
        if (paramDetailVo.getCreateBy() != null) {
            userFeedback.setCreateBy(paramDetailVo.getCreateBy());
        }
        if (StringUtils.isNotBlank(paramDetailVo.getCreateName())) {
            userFeedback.setCreateName(paramDetailVo.getCreateName());
        }
        return userFeedback;
    }


}
