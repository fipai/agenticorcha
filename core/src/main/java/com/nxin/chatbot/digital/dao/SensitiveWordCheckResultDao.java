package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.SensitiveWordCheckResult;
import com.nxin.chatbot.sensitiveWord.domain.param.SensitiveWordStatisticParam;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordStatisticVo;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordTotalStatisticVo;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SensitiveWordCheckResultDao {
    int deleteByPrimaryKey(Long id);

    int insert(SensitiveWordCheckResult record);

    int insertSelective(SensitiveWordCheckResult record);

    /**
     * 批量插入审核记录（同一问题文字+图片分条落库时使用）
     */
    int insertBatch(@Param("list") List<SensitiveWordCheckResult> list);

    SensitiveWordCheckResult selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(SensitiveWordCheckResult record);

    int updateByPrimaryKey(SensitiveWordCheckResult record);

    /**
     * 敏感词过滤统计（按日期分组，按一次问答去重）
     * 同 question_id 下问题/回复多行合并为 1 次，结果取 MAX(check_result)；question_id 为空按行计
     *
     * @param param 查询参数
     * @return 统计结果列表
     */
    List<SensitiveWordStatisticVo> selectStatisticByDay(SensitiveWordStatisticParam param);

    /**
     * 敏感词过滤总数统计（按一次问答去重）
     * 统计去重后 check_result 三种状态总数：1-通过，2-疑似，3-拒绝
     *
     * @return 统计结果
     */
    SensitiveWordTotalStatisticVo selectTotalStatistic();

    /**
     * 查询去重后的 req_url 列表
     * 
     * @return req_url 列表
     */
    List<String> selectDistinctReqUrl();
}