package com.nxin.chatbot.schedule.dao;

import com.nxin.chatbot.schedule.domain.ScheduleCompanySyncOutbox;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface ScheduleOutboxDao {

    int insertSelective(ScheduleCompanySyncOutbox record);

    List<ScheduleCompanySyncOutbox> listRetryable(@Param("limit") int limit);

    int markSuccess(@Param("id") Long id, @Param("now") Date now);

    int markRetryFailed(@Param("id") Long id, @Param("error") String error, @Param("now") Date now);
}
