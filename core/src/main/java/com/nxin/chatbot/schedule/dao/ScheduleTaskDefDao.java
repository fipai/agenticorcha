package com.nxin.chatbot.schedule.dao;

import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface ScheduleTaskDefDao {

    int insertSelective(ScheduleTaskDef record);

    int updateByPrimaryKeySelective(ScheduleTaskDef record);

    ScheduleTaskDef selectByPrimaryKey(@Param("id") Long id);

    ScheduleTaskDef selectByTaskCode(@Param("taskCode") String taskCode);

    int updateStatusById(@Param("id") Long id, @Param("status") Integer status, @Param("updatedBy") Long updatedBy, @Param("now") Date now);

    int softDeleteById(@Param("id") Long id, @Param("deletedBy") Long deletedBy, @Param("now") Date now);

    List<ScheduleTaskDef> listByCreatedBy(SchedulePageRequest request);

    int countByCreatedBy(SchedulePageRequest request);

    List<ScheduleTaskDef> listByExecutorUserId(SchedulePageRequest request);

    int countByExecutorUserId(SchedulePageRequest request);

    List<ScheduleTaskDef> selectByIds(@Param("ids") List<Long> ids);
}
