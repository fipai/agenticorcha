package com.nxin.chatbot.mcp.dao;

import com.nxin.chatbot.mcp.domain.McpServerConfig;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface McpServerConfigDao {

    int insertSelective(McpServerConfig record);

    int updateByPrimaryKeySelective(McpServerConfig record);

    McpServerConfig selectByPrimaryKey(@Param("id") Long id);

    McpServerConfig selectByEnterpriseAndName(@Param("enterpriseId") Long enterpriseId,
                                              @Param("name") String name);

    McpServerConfig selectByEnterpriseAndAlias(@Param("enterpriseId") Long enterpriseId,
                                               @Param("alias") String alias);

    List<McpServerConfig> selectByEnterpriseScope(@Param("enterpriseId") Long enterpriseId,
                                                  @Param("includePlatform") boolean includePlatform,
                                                  @Param("enabled") Boolean enabled,
                                                  @Param("keyword") String keyword);

    List<McpServerConfig> selectByIds(@Param("ids") List<Long> ids);
}
