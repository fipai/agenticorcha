package com.nxin.chatbot.user.dao;

import com.nxin.chatbot.user.domain.UserCardConfig;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserCardConfigDao {
    int deleteByPrimaryKey(Long id);

    int insert(UserCardConfig record);

    int insertSelective(UserCardConfig record);

    UserCardConfig selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(UserCardConfig record);

    int updateByPrimaryKey(UserCardConfig record);


    List<UserCardConfig> selectUserConfigList(@Param("userId") Long userId, @Param("humanCode") String humanCode);


    /**
     * 通过userId和humanCode删除
     * @param userId
     * @param humanCode
     * @return
     */
    int deleteByHumanCodeAndUserId(@Param("userId") Long userId, @Param("humanCode") String humanCode);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int insertBatchSelective(@Param("list")List<UserCardConfig> list);


    /**
     * 查询
     * @param record
     * @return
     */
    UserCardConfig selectUserConfig(UserCardConfig record);
}