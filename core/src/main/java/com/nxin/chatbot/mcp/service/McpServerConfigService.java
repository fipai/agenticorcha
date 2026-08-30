package com.nxin.chatbot.mcp.service;

import com.nxin.chatbot.mcp.domain.param.McpCredentialsParam;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.domain.vo.McpServerConfigVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface McpServerConfigService {

    SysResult<?> create(Long operatorId, McpServerConfigParam param);

    SysResult<?> update(Long operatorId, McpServerConfigParam param);

    SysResult<?> delete(Long operatorId, Long id);

    SysResult<?> getById(Long id);

    SysResult<?> list(McpServerConfigParam param);

    SysResult<?> updateCredentials(Long operatorId, Long id, McpCredentialsParam credentials);

    SysResult<?> clearCredential(Long operatorId, Long id, String field);

    /** 内部：按 ID 批量查（含密钥字段实体，供运行时） */
    List<McpServerConfigVo> listVoByIds(List<Long> ids);
}
