package com.nxin.chatbot.mcp.dao;

import com.nxin.chatbot.mcp.domain.McpHumanBinding;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface McpHumanBindingDao {

    int insertSelective(McpHumanBinding record);

    int insertIgnore(McpHumanBinding record);

    int updateByPrimaryKeySelective(McpHumanBinding record);

    McpHumanBinding selectByHumanAndServer(@Param("humanId") Long humanId,
                                           @Param("mcpServerId") Long mcpServerId);

    List<McpHumanBinding> selectByHumanId(@Param("humanId") Long humanId);

    int softDeleteByHumanAndServer(@Param("humanId") Long humanId,
                                   @Param("mcpServerId") Long mcpServerId,
                                   @Param("updateBy") Long updateBy);

    int softDeleteByMcpServerId(@Param("mcpServerId") Long mcpServerId,
                                @Param("updateBy") Long updateBy);

    int countByMcpServerId(@Param("mcpServerId") Long mcpServerId);
}
