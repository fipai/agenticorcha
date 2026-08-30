package com.nxin.chatbot.llm.openclaw.dao;

import com.nxin.chatbot.llm.openclaw.domain.UserOpenClawBinding;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserOpenClawBindingDao {
    int insertSelective(UserOpenClawBinding record);

    int updateByPrimaryKeySelective(UserOpenClawBinding record);

    UserOpenClawBinding selectBySystemIdAndUserId(@Param("systemId") Integer systemId, @Param("userId") Long userId);
}

