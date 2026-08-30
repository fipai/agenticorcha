package com.nxin.chatbot.schedule.dao;

import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface ScheduleTaskInstanceDao {

    int insertSelective(ScheduleTaskInstance record);

    ScheduleTaskInstance selectByPrimaryKey(@Param("id") Long id);

    ScheduleTaskInstance selectByIdAndExecutor(@Param("id") Long id, @Param("executorUserId") Long executorUserId);

    int casUpdateStatus(@Param("id") Long id, @Param("fromStatus") Integer fromStatus,
                        @Param("toStatus") Integer toStatus, @Param("now") Date now,
                        @Param("workerId") String workerId);

    int batchMarkReady(@Param("ids") List<Long> ids, @Param("now") Date now);

    int markSuccess(@Param("id") Long id, @Param("resultCode") String resultCode,
                    @Param("resultMsg") String resultMsg, @Param("costMs") Long costMs,
                    @Param("resultConversationId") String resultConversationId, @Param("now") Date now);

    int markFailed(@Param("id") Long id, @Param("resultCode") String resultCode,
                   @Param("resultMsg") String resultMsg, @Param("costMs") Long costMs, @Param("now") Date now);

    int markRunningActual(@Param("id") Long id, @Param("now") Date now);

    int markCancelledByStatuses(@Param("id") Long id, @Param("now") Date now, @Param("resultMsg") String resultMsg,
                                @Param("s1") Integer s1, @Param("s2") Integer s2, @Param("s3") Integer s3);

    List<ScheduleTaskInstance> listInitReadyByTaskDefId(@Param("taskDefId") Long taskDefId);

    /**
     * 同任务、同执行人下待执行实例（INIT / READY / RUNNING）。
     */
    List<ScheduleTaskInstance> listPendingByTaskDefIdAndExecutor(@Param("taskDefId") Long taskDefId,
                                                               @Param("executorUserId") Long executorUserId);

    List<ScheduleTaskInstance> listPendingByTaskDefId(@Param("taskDefId") Long taskDefId);

    List<ScheduleTaskInstance> listByTaskDefId(SchedulePageRequest request);

    int countByTaskDefId(SchedulePageRequest request);

    List<ScheduleTaskInstance> listByExecutorUserId(SchedulePageRequest request);

    List<ScheduleTaskInstance> listAllByExecutorUserId(SchedulePageRequest request);

    int countAllByExecutorUserId(SchedulePageRequest request);

    int countByExecutorUserIdWithConversation(SchedulePageRequest request);

    List<ScheduleTaskInstance> listByTaskDefIdAndExecutor(SchedulePageRequest request);

    int countByTaskDefIdAndExecutor(SchedulePageRequest request);

    List<ScheduleTaskInstance> selectLatestByConversationIdsAndExecutor(@Param("conversationIds") List<String> conversationIds,
                                                                        @Param("executorUserId") Long executorUserId);

    List<ScheduleTaskInstance> listRunningTimeout(@Param("beforeTime") Date beforeTime, @Param("limit") int limit);
}
