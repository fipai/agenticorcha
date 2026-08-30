package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.bot.dao.BotChannelDao;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.dao.CommandDao;
import com.nxin.chatbot.digital.dao.CommandGroupDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.KnowledgeBaseDao;
import com.nxin.chatbot.digital.dao.SkillDetailDao;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.mcp.constants.McpConstants;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 企业端归属校验：资源必须属于当前 BizEnv 企业（A-04）。
 */
@Component
public class EnterpriseBindingScopeSupport {

    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private SkillDetailDao skillDetailDao;
    @Resource
    private CommandDao commandDao;
    @Resource
    private CommandGroupDao commandGroupDao;
    @Resource
    private McpServerConfigDao mcpServerConfigDao;
    @Resource
    private BotChannelDao botChannelDao;
    @Resource
    private KnowledgeBaseDao knowledgeBaseDao;

    public DigitalHuman assertHumanOwned(Long humanId, EnterpriseOrgContext org) {
        if (humanId == null) {
            throw new EnterpriseForbiddenException("数字人 id 不能为空");
        }
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human == null) {
            throw new EnterpriseForbiddenException("数字人不存在或无权访问");
        }
        if (!Objects.equals(human.getEnterpriseId(), org.enterpriseId())) {
            throw new EnterpriseForbiddenException("无权访问其他企业数字人");
        }
        return human;
    }

    /** 企业端技能（function_detail） */
    public FunctionDetail assertSkillOwned(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("技能 id 不能为空");
        }
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(id);
        assertEnterpriseMatch(detail == null ? null : detail.getEnterpriseId(), org, "技能");
        return detail;
    }

    public FunctionDetail assertSkillOwnedByCode(String code, EnterpriseOrgContext org) {
        if (StringUtils.isBlank(code)) {
            throw new EnterpriseForbiddenException("技能 code 不能为空");
        }
        FunctionDetail detail = functionDetailDao.selectByCode(code.trim());
        assertEnterpriseMatch(detail == null ? null : detail.getEnterpriseId(), org, "技能");
        return detail;
    }

    /** 企业端工具（skill_detail） */
    public SkillDetail assertToolOwned(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("工具 id 不能为空");
        }
        SkillDetail detail = skillDetailDao.selectByPrimaryKey(id);
        assertEnterpriseMatch(detail == null ? null : detail.getEnterpriseId(), org, "工具");
        return detail;
    }

    public Command assertCommandOwned(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("指令 id 不能为空");
        }
        Command command = commandDao.selectByPrimaryKey(id);
        assertEnterpriseMatch(command == null ? null : command.getEnterpriseId(), org, "指令");
        return command;
    }

    public CommandGroup assertCommandGroupOwned(Long groupId, EnterpriseOrgContext org) {
        if (groupId == null) {
            throw new EnterpriseForbiddenException("指令分类 id 不能为空");
        }
        CommandGroup group = commandGroupDao.selectByPrimaryKey(groupId);
        assertEnterpriseMatch(group == null ? null : group.getEnterpriseId(), org, "指令分类");
        return group;
    }

    /**
     * MCP 写路径：仅本企业资源（不可改平台共享 enterprise_id=0）。
     */
    public McpServerConfig assertMcpOwned(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("MCP id 不能为空");
        }
        McpServerConfig config = mcpServerConfigDao.selectByPrimaryKey(id);
        assertEnterpriseMatch(config == null ? null : config.getEnterpriseId(), org, "MCP 服务");
        return config;
    }

    /**
     * MCP 读路径：本企业或平台共享（enterprise_id=0）。
     */
    public McpServerConfig assertMcpReadable(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("MCP id 不能为空");
        }
        McpServerConfig config = mcpServerConfigDao.selectByPrimaryKey(id);
        if (config == null) {
            throw new EnterpriseForbiddenException("MCP 服务不存在或无权访问");
        }
        Long owner = config.getEnterpriseId() == null
            ? McpConstants.PLATFORM_ENTERPRISE_ID
            : config.getEnterpriseId();
        if (!Objects.equals(owner, org.enterpriseId())
            && !Objects.equals(owner, McpConstants.PLATFORM_ENTERPRISE_ID)) {
            throw new EnterpriseForbiddenException("无权访问其他企业 MCP 服务");
        }
        return config;
    }

    public BotChannel assertChannelOwned(Long id, EnterpriseOrgContext org) {
        if (id == null) {
            throw new EnterpriseForbiddenException("通道 id 不能为空");
        }
        BotChannel channel = botChannelDao.selectByPrimaryKey(id);
        assertEnterpriseMatch(channel == null ? null : channel.getEnterpriseId(), org, "通道");
        return channel;
    }

    public KnowledgeBase assertKnowledgeOwned(Long knowledgeId, EnterpriseOrgContext org) {
        if (knowledgeId == null) {
            throw new EnterpriseForbiddenException("知识库 id 不能为空");
        }
        KnowledgeBase base = knowledgeBaseDao.selectByPrimaryKey(knowledgeId);
        if (base == null) {
            throw new EnterpriseForbiddenException("知识库不存在或无权访问");
        }
        if (!Objects.equals(base.getEnterpriseId(), enterpriseIdString(org))) {
            throw new EnterpriseForbiddenException("无权访问其他企业知识库");
        }
        return base;
    }

    public String enterpriseIdString(EnterpriseOrgContext org) {
        return String.valueOf(org.enterpriseId());
    }

    private void assertEnterpriseMatch(Long resourceEnterpriseId, EnterpriseOrgContext org, String label) {
        if (resourceEnterpriseId == null && org == null) {
            throw new EnterpriseForbiddenException(label + "不存在或无权访问");
        }
        if (resourceEnterpriseId == null) {
            throw new EnterpriseForbiddenException(label + "不存在或无权访问");
        }
        if (!Objects.equals(resourceEnterpriseId, org.enterpriseId())) {
            throw new EnterpriseForbiddenException("无权访问其他企业" + label);
        }
    }
}
