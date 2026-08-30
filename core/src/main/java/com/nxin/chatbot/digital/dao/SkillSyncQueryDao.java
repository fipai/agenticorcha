package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.vo.SkillSyncCandidateVo;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 技能同步候选数据查询（增量 / 归档）。
 */
@Repository
public interface SkillSyncQueryDao {

    /**
     * 增量正常同步候选：数据集 + 权限中心绑定 + 非创建中；process_desc 有则推送、无则不传。
     *
     * @param sourceSystem   来源系统标识（权限 id 变更检测用）
     * @param remoteCursor   仅查 update_time 晚于此时间的记录；首次全量时传极小默认值（如 epoch）
     */
    List<SkillSyncCandidateVo> selectIncrementalNormalCandidates(@Param("sourceSystem") String sourceSystem,
        @Param("remoteCursor") Date remoteCursor);

    /**
     * 归档候选：映射表已有记录，但不再满足同步范围（不含物理删除，删除走事件快照）。
     *
     * @param sourceSystem 来源系统标识
     * @param remoteCursor 同 {@link #selectIncrementalNormalCandidates}
     */
    List<SkillSyncCandidateVo> selectArchiveCandidates(@Param("sourceSystem") String sourceSystem,
        @Param("remoteCursor") Date remoteCursor);
}
