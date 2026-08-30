package com.nxin.chatbot.digital.controller.function;

import com.nxin.chatbot.common.properties.IntegrationGeneralSkillsProperties;
import com.nxin.chatbot.digital.domain.param.UserGeneralSkillsDescRequest;
import com.nxin.chatbot.digital.service.function.UserGeneralSkillsResolver;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务端集成：用户有权限的标准版技能描述（供外部系统调用，不经 CAS）。
 */
@RestController
@RequestMapping("/api/portal/v1/skill/general-skills")
public class GeneralSkillsPortalController {

    private static final Logger logger = LoggerFactory.getLogger(GeneralSkillsPortalController.class);

    private static final String HEADER_API_KEY = "X-API-Key";

    @Resource
    private UserGeneralSkillsResolver userGeneralSkillsResolver;

    @Resource
    private IntegrationGeneralSkillsProperties integrationGeneralSkillsProperties;

    @Value("${ai.brain.use-enterprise-skill:false}")
    private boolean useEnterpriseSkill;

    /**
     * 返回用户有权限、{@code version_type=2} 且 {@code skill_md_description} 非空的技能 Map（key 为 english_name，value 为 description）。
     * 鉴权：请求头 {@code X-API-Key}（Apollo {@link IntegrationGeneralSkillsProperties#APOLLO_CONFIG_KEY} JSON {@code apiKeys}）。
     */
    @PostMapping("/descriptions")
    public SysResult<?> listPermittedSkillDescriptions(HttpServletRequest request,
                                                       @RequestBody UserGeneralSkillsDescRequest body) {
        if (!integrationGeneralSkillsProperties.matchesApiKey(request.getHeader(HEADER_API_KEY))) {
            logger.warn("[general-skills-portal] api-key rejected");
            return SysResult.fail("未授权");
        }
        if (body == null || body.getUserId() == null || body.getGroupId() == null) {
            return SysResult.fail("userId、groupId不能为空");
        }
        if (useEnterpriseSkill && body.getEnterpriseId() == null) {
            return SysResult.fail("enterpriseId不能为空");
        }
        Map<String, String> descriptions = userGeneralSkillsResolver.resolveDescriptionMap(
            body.getUserId(), body.getGroupId(), body.getEnterpriseId(), body.getHumanId(), body.getIsFarm());
        logger.info("[general-skills-portal] boId={}, groupId={}, conversationId={}, size={}",
            body.getUserId(), body.getGroupId(), body.getConversationId(), descriptions.size());
        return SysResult.success(descriptions);
    }
}
