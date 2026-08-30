package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.service.ConversationSessionContextService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailCreateStateEnum;
import com.nxin.chatbot.digital.service.DigitalExpertMindsetService;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.engram.service.EngramMemoryOrchestrator;
import com.nxin.chatbot.llm.domain.*;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ResponseMode;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.llm.service.channel.zxh.ZXH2Service;
import com.nxin.chatbot.mcp.service.McpHumanBindingService;
import com.nxin.chatbot.bot.support.BotChannelAuthHttpSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.usagequota.service.PrivatizationOpenService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.nxin.common.constants.Constants.DEFAULT_PIG_FARM_ID;
import static com.nxin.common.constants.Constants.SPRING_PROFILES_ACTIVE;

/**
 * 通道-猪小慧2.0
 *
 * @author slj
 * @date 2024/08/29 13:35
 **/
@Service
@Slf4j
public class Zxh2Channel extends AbstractChannel implements LLMChannel {

    private static final Logger LLM_PARAMS_LOG = LoggerFactory.getLogger("llm.params");

    /**
     * datasetToken 缺失时下发给 Agent 的占位 JWT（三段式、无验签意义，仅满足形态校验）。
     */
    private static final String PLACEHOLDER_DATASET_TOKEN =
            "eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0.eyJ1c2VyX2lkIjoiMCIsImVudGVycHJpc2VfaWQiOiIwIiwiZ3JvdXBfaWQiOiIwIiwibWVudV9pZCI6IjAifQ.cGxhY2Vob2xkZXI";

    public static final String CALLBACK_API = ConfigService.getAppConfig().getProperty("app.zxh2callbackApi", "https://chatapi.t.nxin.com/api/portal/v1/llm/qa/zxh2/callback");

//    public static final JSONObject LLM_PARAMS = ElasticSearchUtil.getInstance().GetRequestFormats("json/llmParams2.json");


    /**
     * pig_farm
     * nxin_knowledge
     * fragmented_knowledge
     * reference_links
     * pig_disease
     */
//    public static final List<String> knowledge = List.of("pig_farm", "nxin_knowledge", "fragmented_knowledge", "table_links", "pig_disease");
    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;
    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;
    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;
    @Resource
    private ZXH2Service zxh2Service;
    @Resource
    private RedisCache redisCache;
    @Resource
    private FunctionSkillService functionSkillService;
    @Resource
    private FunctionAIBrainService functionAIBrainService;
    @Resource
    private ApiSetClient apiSetClient;
    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;
    @Resource
    private EngramMemoryOrchestrator engramMemoryOrchestrator;
    @Resource
    private ConversationSessionContextService conversationSessionContextService;
    @Resource
    private McpHumanBindingService mcpHumanBindingService;
    @Resource
    private PrivatizationOpenService privatizationOpenService;

    /**
     * 核心：会话接口
     *
     * @param webhookVo 参数
     * @return 聊天返回
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        //1、组合参数 :样例见llmParams2.json
        JSONObject params = handleParams(webhookVo, digitalHuman, botChannel);
        redisCache.setCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getConversationId(),webhookVo.getQuestionId())),webhookVo , 20, TimeUnit.MINUTES);
        //2、发送请求
        String host = botChannel.getHost();
        String path = botChannel.getPath();
//        String result = HttpClientService.doPostJson(host + path, null, params.toJSONString());
        //流式返回条件：1、数字人配置流式  2、通道配置流式
        if (botChannel.getResponseMode().equals(ResponseMode.STREAMING.getCode())) {
            //1.0 流式触发
            markChannelRequestStart(webhookVo, botChannel);
            logZxh2ModelParams("webhook-stream-bypass", params, botChannel);
            zxh2Service.getAsyncStreamChatChannel(webhookVo, params, botChannel, digitalHuman, SSEChannel.BYPASS);
            //2.0 返回 生成中caption
            List<ReplyData> res = new ArrayList<>(1);
            ReplyData replyData = new ReplyData();
            JSONObject customs = getCustoms(webhookVo);
            replyData.setCustoms(customs);
            replyData.setRecipient_id(webhookVo.getSender());
            replyData.setType(CallbackType.CAPTION.getCode());
            replyData.setMessageRound(webhookVo.getMessageRound());
            replyData.setQuestionId(webhookVo.getQuestionId());
            replyData.setAppId(webhookVo.getAppId());
//            replyData.setText("模型开始分析，分解任务并拆解指令，获得用户和组织信息，确认数据结构，并进行数据权限认证");
            replyData.setText("");
            res.add(replyData);
            return SysResult.success(res);
        } else {
            String result = null;
            log.info("【webhook】:【{}】：通道名：{},用户参数：{}，模型参数：{}，feedback_id：{},conversation_in:{}",
                    webhookVo.getTs(),
                    botChannel.getName(),
                    params.getJSONObject("env").toJSONString(),
                    params.getJSONObject("agent_data").toJSONString(),
                    params.getString("feedback_id"),
                    params.getString("conversation_id"));
            try {
                logZxh2ModelParams("webhook", params, botChannel);
                result = OkHttpClientManager.postRequest(host + path, params.toJSONString(),
                        BotChannelAuthHttpSupport.buildHttpHeaders(botChannel), 6000);
            } catch (Exception e) {
                log.error("【ZXH2.0模型调用异常】{}", e.getMessage());
            }
            if (null == result) {
                log.error("【模型调用异常】:时间【{}】：通道名：{},参数：{}", webhookVo.getTs(), botChannel.getName(), params.getString("feedback_id"));
            }
            //3、组合结果
            List<ReplyData> res = handleResult(result, webhookVo, params);
            return SysResult.success(res);
        }

    }

    /**
     * 处理请求参数
     *
     * {
     *     "user_chats": [
     *         {
     *             "role": "user",
     *             "content": "你好"
     *         }
     *     ],
     *     "skills": {},
     *     "feedback_id": "message-round:$1166503851785146:$735,2171568613219841:$1734419391953#5b9a0e921e7b44449aabe95b837ffb1c",
     *     "callback_api": "https://chatapi.nxin.com/api/portal/v1/llm/qa/zxh2/callback",
     *     "agent_data": {
     *         "role_name": "",
     *         "role_settings": "你是非常有用的助手",
     *         "model_name": "chat-glm-4",
     *         "model_type": 1,
     *         "temperature": "0"
     *     },
     *     "knowledge_base": [
     *         "shenmo_school_knowledge"
     *     ],
     *     "mcp_services": [
     *         {
     *             "id": 1,
     *             "alias": "web_search",
     *             "description": "服务描述",
     *             "transport_type": "http-streamable",
     *             "url": "https://example.com/mcp",
     *             "auth_type": "bearer",
     *             "auth_config": {},
     *             "advanced_config": {}
     *         }
     *     ],
     *     "zsk_knowledge" {
     *
     *     }
     *     "env": {
     *         "userId": "3232431",
     *         "enterpriseId": "2404981",
     *         "groupId": "2379608",
     *         "location_info": "北京市",
     *         "expert_channel": "0",
     *         "pigFarmId": "2103231752110001077"
     *     },
     *     "ext_config": {
     *         "code": "4565132"
     *     }
     * }
     *
     * @param webhookVo     webhookVo
     * @param digitalHuman  digitalHuman
     * @return JSONObject
     */
    private JSONObject handleParams(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        JSONObject params = new JSONObject();
        // 1、聊天记录
        JSONArray userChats = new JSONArray();
        // 1.1补充最新问题
        JSONObject newQuestion = new JSONObject(2);
        JSONObject msgInput = null;
        newQuestion.put("role", UserChats.ROLE_USER);
        newQuestion.put("content", resolveUserQuestionContent(webhookVo));
        //文件参数
        if (null != webhookVo.getMessages()) {
            if (null != webhookVo.getMessages().getFileUrl()) {
                newQuestion.put("fileUrl", webhookVo.getMessages().getFileUrl());
            }
            if (null != webhookVo.getMessages().getFileType()) {
                newQuestion.put("fileType", webhookVo.getMessages().getFileType());
            }
        }
        if (null != webhookVo.getMsgInput()) {
            msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            newQuestion.putAll(msgInput);
        }
        msgInput = digitalHumanKnowledgeService.mergeBoundZskIntoMsgInput(
                digitalHuman, parseLongIdOrNull(webhookVo.getEnterpriseId()), msgInput);
        if (msgInput != null && !msgInput.isEmpty()) {
            newQuestion.putAll(msgInput);
        }
        if (!newQuestion.containsKey("userId") && StringUtils.isNotEmpty(webhookVo.getBoId())) {
            newQuestion.put("userId", webhookVo.getBoId());
        }
        // 工具创建等场景前端可不传 datasetToken；user_chats 仍需占位，避免 Agent 运行时判空
        fillBlankDatasetTokenOnUserChat(newQuestion);
        prependSessionContextToUserChats(userChats, webhookVo);
        userChats.add(newQuestion);
        params.put("user_chats",userChats);
        //2 skills 数据
        String conversationId = redisCache.getCacheObject(RedisConstants.getZxh2ConversationIdByRoundIdKey(webhookVo.getMessageRound()));
        if (digitalHuman.getRoleType().toString().equals(RoleType.ZXH2.getId())) {
            //2.1 获取所有的技能(工具)
            params.put("skills", digitalHumanSkillsService.getHumanAllSkillMetaDataCache(digitalHuman.getId()));
            // 2.2 获取功能
            params.put("function_skills_info", botChannel.getFunctionSkillMetaInfo());
            // 2.3 AI大脑补充的信息
            assembleAiBrainParams(webhookVo, digitalHuman.getId(), params, conversationId, botChannel.getBotId());
        }
        //3 feedback_id callback_api
        //判断开启模板回复 拼接 回调字符串
        params.put("feedback_id", LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId()));
        params.put("callback_api", CALLBACK_API);
        params.put("streaming_callback_api", CALLBACK_API);
        //4 conversation_id
        if (null != conversationId) {
            params.put("conversation_id", conversationId);
        } else {
            params.put("conversation_id", webhookVo.getConversationId());
        }

        //5 agent_data
        JSONObject agentData = new JSONObject(5);
        agentData.put("role_name", digitalHuman.getScenario());
        agentData.put("role_settings", digitalHuman.getDefinition());
        agentData.put("model_name", digitalHuman.getModelName());
        agentData.put("model_type", digitalHuman.getModelType() == null ? 1 : digitalHuman.getModelType());
        agentData.put("temperature", digitalHuman.getTemperature());
        params.put("agent_data", agentData);
        engramMemoryOrchestrator.prepareTurn(webhookVo, agentData, params.getString("feedback_id"));
        //6 知识库 knowledge_base
        List<JSONObject> knowledgeCacheInfoByHumanIdV3 = digitalHumanKnowledgeService.getKnowledgeCacheInfoByHumanIdV3(
                digitalHuman, parseLongIdOrNull(webhookVo.getEnterpriseId()));
        params.put("knowledge_base", knowledgeCacheInfoByHumanIdV3);
        // 6.1 数字人绑定的 MCP 服务配置（含凭据，供 Agent 直连）
        applyMcpServices(params, digitalHuman);
        // 6.2 zsk 知识库
        JSONObject zskKnowledge = ZskMsgInputSupport.buildZskKnowledgePayload(msgInput);
        if (!zskKnowledge.isEmpty()) {
            params.put("zsk_knowledge", zskKnowledge);
        }
        //7 env
        JSONObject authorization = new JSONObject();
        authorization.put("userId", webhookVo.getBoId());
        authorization.put("enterpriseId", webhookVo.getEnterpriseId());
        authorization.put("groupId", webhookVo.getGroupId());
        authorization.put("location_info", webhookVo.getLocationInfo());
        authorization.put("reply_id",webhookVo.getQuestionId()+"_1");
        // env.datasetToken：msgInput 有值透传，否则占位（与 user_chats 策略一致，但只读不回写 msgInput）
        authorization.put("datasetToken", resolveDatasetTokenForEnv(msgInput));
        //专家分析分支 0-不走 1-走 2
        if (null != webhookVo.getMsgInput()) {
            if (msgInput.containsKey("expert_channel")) {
                authorization.put("expert_channel", msgInput.getString("expert_channel"));
            } else {
                authorization.put("expert_channel", "0");
            }
            if (msgInput.containsKey("exId")){
                authorization.put("exId", msgInput.getString("exId"));
            }
        } else {
            authorization.put("expert_channel", "0");
        }
        authorization.put("location_info", webhookVo.getLocationInfo());
        //场级id
        if (StringUtils.isNotEmpty(webhookVo.getFactoryId()) && StringUtils.isNotEmpty(webhookVo.getFactoryKey())) {
            String factoryKey = webhookVo.getFactoryKey();
            if (!SPRING_PROFILES_ACTIVE.equals("pro") && "pigFarmId".equals(factoryKey)) {
                authorization.put(factoryKey, DEFAULT_PIG_FARM_ID);
            } else {
                authorization.put(factoryKey, webhookVo.getFactoryId());
            }
        }
        log.info("会话 authorization：----->【{}】", authorization.toJSONString());
        params.put("env", authorization);
        applyChannelExtConfig(params, botChannel);
        //8 专家思路 expert_mindset
        JSONObject expertMindset = digitalExpertMindsetService.getExpertMindsetMetaDataCacheListByHumanId(digitalHuman.getId());
        params.put("expert_mindset", expertMindset);
        // 缓存认证数据参数 用户参数authorization key= feedback_id 有效时长10分钟 模型消息回调处取用
        log.info("缓存认证数据参数,key:【{}】,value:【{}】", params.getString("feedback_id"), authorization);
        redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + params.getString("feedback_id"), authorization, 10, TimeUnit.MINUTES);
        // 缓存feedback_id 和boId
        cacheFeedbackIdAndBoId(webhookVo, params);
        return params;
    }

    /**
     * digital_human_channel.ext_config → 模型请求顶层 ext_config（与 env 同级）。
     */
    private static void applyChannelExtConfig(JSONObject params, BotChannel botChannel) {
        if (botChannel == null || botChannel.getChannelExtConfig() == null
            || botChannel.getChannelExtConfig().isEmpty()) {
            return;
        }
        params.put("ext_config", botChannel.getChannelExtConfig());
    }

    /**
     * 数字人绑定的 MCP → 顶层 {@code mcp_services}（与 knowledge_base 同级）。
     */
    private void applyMcpServices(JSONObject params, DigitalHuman digitalHuman) {
        if (params == null || digitalHuman == null || digitalHuman.getId() == null) {
            return;
        }
        try {
            JSONArray mcpServices = mcpHumanBindingService.listEnabledRuntimeConfigsByHumanId(digitalHuman.getId());
            params.put("mcp_services", mcpServices == null ? new JSONArray() : mcpServices);
        } catch (Exception e) {
            log.warn("加载数字人 MCP 配置失败 humanId={}: {}", digitalHuman.getId(), e.getMessage());
            params.put("mcp_services", new JSONArray());
        }
    }

    private void assembleAiBrainParams(WebhookVo webhookVo, Long humanId, JSONObject params,
        String conversationId, Long botId) {
        params.put("at_general_skill_info", new JSONObject());
        params.put("general_skills_info",  new ArrayList<>());
        params.put("at_dataset_meta_list",  new ArrayList<>());
        params.put("dataset_meta_list",  new ArrayList<>());
        if (StringUtils.isBlank(conversationId)) {
            conversationId = webhookVo.getConversationId();
        }
        JSONObject msgInputJson = StringUtils.isNotBlank(webhookVo.getMsgInput())
            ? JSONObject.parseObject(webhookVo.getMsgInput()) : null;
        String datasetToken = msgInputJson != null ? msgInputJson.getString("datasetToken") : null;
        boolean isAiBrain = msgInputJson != null && msgInputJson.containsKey("sourceKey")
            && FunctionCategoryEnum.AI_BRAIN.getCode().equals(msgInputJson.getString("sourceKey"));
        boolean loadDatasetViaApiSet = privatizationOpenService.isDataSpacePermission(
            webhookVo.getEnterpriseId(), webhookVo.getGroupId());
        if (!loadDatasetViaApiSet) {
            log.debug("legacy permission: skip PDPI/ApiSet dataset path, enterpriseId={}, groupId={}",
                webhookVo.getEnterpriseId(), webhookVo.getGroupId());
        }

        // 1）zxh2 通道默认下发用户可访问技能；AI 大脑 @技能 / skillIds 在此基础上覆盖或增补
        //    general_skills_info 经 listPublishedGeneralSkillsMetaInfo 仅已发布；@技能默认视为已发布，不过滤
        FunctionSkillMetaInfo atSkillMeta = null;
        if (isAiBrain && msgInputJson.containsKey("atSkillId")) {
            String atSkillId = msgInputJson.getString("atSkillId");
            log.info("userId:{}【@技能】{}", webhookVo.getBoId(), atSkillId);
            atSkillMeta = functionSkillService.getFunctionSkillMetaInfo(
                Long.parseLong(atSkillId), datasetToken, loadDatasetViaApiSet);
            params.put("at_general_skill_info", atSkillMeta);
        }
        List<FunctionSkillMetaInfo> generalSkills;
        Set<Long> functionIds = resolveGeneralSkillsFunctionIds(webhookVo, msgInputJson, botId, isAiBrain);
        // 增加数字人绑定的技能
        functionAIBrainService.mergeAssociateHumanBoundSkillIds(functionIds, humanId);
        if (CollectionUtils.isEmpty(functionIds)) {
            generalSkills = atSkillMeta != null ? List.of(atSkillMeta) : List.of();
        } else {
            generalSkills = functionSkillService.listPublishedGeneralSkillsMetaInfo(
                new ArrayList<>(functionIds), datasetToken, loadDatasetViaApiSet);
        }
        if (atSkillMeta != null) {
            generalSkills = ensureAtSkillInGeneralSkills(generalSkills, atSkillMeta);
        }
        params.put("general_skills_info", generalSkills);

        // 2）数据集补参仍仅在 AI 大脑（sourceKey=ai_brain）且新版权限 data-space 时执行
        if (!isAiBrain || !loadDatasetViaApiSet) {
            return;
        }
        if (msgInputJson.containsKey("atMetadataIds")) {
            String atMetadataIds = msgInputJson.getString("atMetadataIds");
            if (StringUtils.isNotBlank(atMetadataIds)) {
                List<String> metadataIdList = Arrays.stream(StringUtils.split(atMetadataIds, ",")).toList();
                JSONArray datasetMetaList = apiSetClient.getDatasetMetaListForSkillMetabase(metadataIdList, datasetToken);
                params.put("at_dataset_meta_list", datasetMetaList);
            }
        } else {
            String boId = webhookVo.getBoId();
            if (StringUtils.isBlank(boId)) {
                log.warn("assembleAiBrainParams() userId:{} 传入的boId为空", webhookVo.getBoId());
                return;
            }
            String groupId = webhookVo.getGroupId();
            if (StringUtils.isBlank(groupId)) {
                log.warn("assembleAiBrainParams() userId:{} 传入的groupId为空", webhookVo.getBoId());
                return;
            }
            List<String> datasetCodes = architecturePrivilegesService.listUserDatasetCodesWithCache(Long.parseLong(boId), Long.parseLong(groupId), conversationId);
            log.info("userId:{} 有权限的数据集id列表{}", webhookVo.getBoId(), datasetCodes);
            if (CollectionUtils.isEmpty(datasetCodes)) {
                log.warn("userId:{}, groupId:{} 未查询到用户有权限的数据集", webhookVo.getBoId(), groupId);
                return;
            }
            JSONArray datasetMetaList = apiSetClient.getDatasetMetaListForSkillMetabase(datasetCodes, datasetToken);
            params.put("dataset_meta_list", datasetMetaList);
        }
    }

    /**
     * 解析 general_skills_info 候选 function_id（不含数字人绑定；由调用方统一 {@link FunctionAIBrainService#mergeAssociateHumanBoundSkillIds}）。
     * <p>{@code msgInput.autoIncludeMySkills=false} 时跳过企业树/订阅/权限中心/自建，仅下发 Apollo 默认系统技能。</p>
     */
    private Set<Long> resolveGeneralSkillsFunctionIds(WebhookVo webhookVo, JSONObject msgInputJson, Long botId,
        boolean isAiBrain) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        if (isAiBrain && msgInputJson != null && msgInputJson.containsKey("skillIds")
            && !msgInputJson.containsKey("atSkillId")) {
            String skillIds = msgInputJson.getString("skillIds");
            List<Long> skillIdList = parseSkillIdList(skillIds);
            List<Long> mergedSkillIds = isAddDefaultSkillsBot(botId)
                ? mergeSkillIdsWithDefaultPermissionSkills(skillIdList)
                : skillIdList;
            log.info("userId:{}传入的技能id列表{}, 合并默认技能后{}", webhookVo.getBoId(), skillIds, mergedSkillIds);
            ids.addAll(mergedSkillIds);
            return ids;
        }
        // autoIncludeMySkills=false：不下发企业树∩订阅 / 权限中心 / 自建等「我的技能」，仅 Apollo 默认系统技能
        if (msgInputJson != null && Boolean.FALSE.equals(msgInputJson.getBoolean("autoIncludeMySkills"))) {
            ids.addAll(functionAIBrainService.listDefaultPermissionSkillIds());
            log.info("resolveGeneralSkillsFunctionIds() autoIncludeMySkills=false, 仅下发 Apollo 默认系统技能, boId={}",
                webhookVo.getBoId());
            return ids;
        }
        String boId = webhookVo.getBoId();
        String groupId = webhookVo.getGroupId();
        if (StringUtils.isBlank(boId)) {
            log.warn("resolveGeneralSkillsFunctionIds() boId为空, groupId={}", groupId);
            return ids;
        }
        if (StringUtils.isBlank(groupId)) {
            log.warn("resolveGeneralSkillsFunctionIds() groupId为空, 仅下发 Apollo 默认系统技能, boId={}", boId);
            ids.addAll(functionAIBrainService.listDefaultPermissionSkillIds());
            return ids;
        }
        Boolean isFarm = msgInputJson != null && msgInputJson.containsKey("isFarm")
            ? msgInputJson.getBoolean("isFarm") : null;
        Long enterpriseId = parseLongIdOrNull(webhookVo.getEnterpriseId());
        ids.addAll(functionAIBrainService.getPortalGeneralSkillsFunctionIds(
            Long.parseLong(boId), Long.parseLong(groupId), enterpriseId, isFarm, true,
            FunctionVersionTypeEnum.STANDARD.getCode()));
        return ids;
    }

    private static Long parseLongIdOrNull(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 通道要求 {@code at_general_skill_info.name} 须出现在 {@code general_skills_info} 中；
     * @ 的技能可能不在用户已开通列表（权限过滤或同名消解后剔除），需补入。
     */
    private List<FunctionSkillMetaInfo> ensureAtSkillInGeneralSkills(List<FunctionSkillMetaInfo> generalSkills,
        FunctionSkillMetaInfo atSkill) {
        if (atSkill == null) {
            return generalSkills != null ? generalSkills : List.of();
        }
        if (containsSkillMeta(generalSkills, atSkill.getFunctionId(), atSkill.getSkillEnglishName())) {
            return generalSkills;
        }
        List<FunctionSkillMetaInfo> merged = new ArrayList<>(
            (generalSkills != null ? generalSkills.size() : 0) + 1);
        if (!CollectionUtils.isEmpty(generalSkills)) {
            merged.addAll(generalSkills);
        }
        merged.add(atSkill);
        return merged;
    }

    private static boolean containsSkillMeta(List<FunctionSkillMetaInfo> skills, Long functionId,
        String skillEnglishName) {
        if (CollectionUtils.isEmpty(skills)) {
            return false;
        }
        for (FunctionSkillMetaInfo skill : skills) {
            if (skill == null) {
                continue;
            }
            if (functionId != null && functionId.equals(skill.getFunctionId())) {
                return true;
            }
            if (StringUtils.isNotBlank(skillEnglishName) && skillEnglishName.equals(skill.getSkillEnglishName())) {
                return true;
            }
        }
        return false;
    }

    private static List<Long> parseSkillIdList(String skillIds) {
        if (StringUtils.isBlank(skillIds)) {
            return List.of();
        }
        return Arrays.stream(skillIds.split(",")).map(Long::parseLong).toList();
    }

    /**
     * 保留前端 skillIds 顺序，末尾追加 Apollo 默认系统技能（去重）。
     */
    private List<Long> mergeSkillIdsWithDefaultPermissionSkills(List<Long> skillIdList) {
        LinkedHashSet<Long> merged = new LinkedHashSet<>(skillIdList);
        for (Long defaultSkillId : functionAIBrainService.listDefaultPermissionSkillIds()) {
            if (defaultSkillId != null) {
                merged.add(defaultSkillId);
            }
        }
        return new ArrayList<>(merged);
    }

    /**
     * 当前 bot 是否在 Apollo {@link ConstantsSystem#ADD_DEFAULT_SKILLS_BOT_LIST_APOLLO_KEY} 中，需合并默认系统技能。
     */
    private boolean isAddDefaultSkillsBot(Long botId) {
        if (botId == null) {
            return false;
        }
        return loadAddDefaultSkillsBotIds().contains(botId);
    }

    /**
     * 读取 Apollo {@link ConstantsSystem#ADD_DEFAULT_SKILLS_BOT_LIST_APOLLO_KEY}，值为 JSON 数字数组。
     */
    private static List<Long> loadAddDefaultSkillsBotIds() {
        String raw = ConfigService.getAppConfig()
            .getProperty(ConstantsSystem.ADD_DEFAULT_SKILLS_BOT_LIST_APOLLO_KEY, "[]");
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        try {
            List<Long> ids = JSON.parseArray(raw.trim(), Long.class);
            if (CollectionUtils.isEmpty(ids)) {
                return List.of();
            }
            return ids.stream().filter(Objects::nonNull).distinct().toList();
        } catch (Exception e) {
            log.warn("解析 {} 失败: {}", ConstantsSystem.ADD_DEFAULT_SKILLS_BOT_LIST_APOLLO_KEY, e.getMessage());
            return List.of();
        }
    }

    /**
     * 处理返回结果
     *
     * @param result    回复
     * @param webhookVo 参数
     * @return 结果
     */
    public List<ReplyData> handleResult(String result, WebhookVo webhookVo, JSONObject params) {
        log.info("【猪小慧2.0模型】返回结果：{}", result);
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject customs = getCustoms(webhookVo);
        replyData.setCustoms(customs);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        replyData.setAppId(webhookVo.getAppId());
//        replyData.setText("模型开始分析，分解任务并拆解指令，获得用户和组织信息，确认数据结构，并进行数据权限认证");
        replyData.setText("");
        SSEChannel sseChannel = SSEChannel.getChannel(customs.getString("sseChannel"));
        if (StringUtils.isNotEmpty(result)) {
            JSONObject response = JSONObject.parseObject(result);
            if (response.getIntValue("code") != 0) {
                replyData.setText(ERROR_CONTENT_2);
                replyData.setType(CallbackType.REPLY.getCode());
                runNextFinish(webhookVo, ERROR_CONTENT_2, sseChannel);
                runStepReplyZnt(webhookVo, "finish", 800, 6, CallbackType.CAPTION.getCode(), "ZXH2.0");
            } else {
                String conversationId = response.getJSONObject("data").getString("conversation_id");
                if (null == conversationId) {
                    replyData.setText(ERROR_CONTENT_2);
                    replyData.setType(CallbackType.REPLY.getCode());
                    runNextFinish(webhookVo, ERROR_CONTENT_2, sseChannel);
                    runStepReplyZnt(webhookVo, "finish", 800, 6, CallbackType.CAPTION.getCode(), "ZXH2.0");
                } else {
//                    replyData.setText("模型开始分析，分解任务并拆解指令，获得用户和组织信息，确认数据结构，并进行数据权限认证");
                    replyData.setText("");
                    redisCache.setCacheObject(RedisConstants.getZxh2ConversationIdByRoundIdKey(webhookVo.getMessageRound()), conversationId, 10, TimeUnit.MINUTES);
                }
            }
        } else {
            replyData.setText(ERROR_CONTENT_2);
            replyData.setType(CallbackType.REPLY.getCode());
            runNextFinish(webhookVo, ERROR_CONTENT_2, sseChannel);
            runStepReplyZnt(webhookVo, "finish", 800, 6, CallbackType.CAPTION.getCode(), "ZXH2.0");
        }
        res.add(replyData);
        return res;
    }

    /**
     * 2 核心：  会话接口 -ChatChannel 聊天通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        markChannelRequestStart(webhookVo, botChannel);
        //1、组合参数 :样例见llmParams2.json
        JSONObject params = handleParamsChatChannel(webhookVo, digitalHuman, botChannel);
        //2、发送请求
        logZxh2ModelParams("webhookChatChannel", params, botChannel);
        redisCache.setCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getConversationId(),webhookVo.getQuestionId())),webhookVo , 20, TimeUnit.MINUTES);
        //流式返回条件：1、数字人配置流式  2、通道配置流式
        if (botChannel.getResponseMode().equals(ResponseMode.STREAMING.getCode())) {
            //2.1 流式触发
            zxh2Service.getAsyncStreamChatChannel(webhookVo, params, botChannel, digitalHuman, SSEChannel.CHAT_BOT);
        } else {
            //2.2 非流式
            String result = null;
            try {
                String requestUrl = botChannel.getHost() + botChannel.getPath();
                result = OkHttpClientManager.postRequest(requestUrl, params.toJSONString(),
                        BotChannelAuthHttpSupport.buildHttpHeaders(botChannel), 6000);
            } catch (Exception e) {
                log.error("【ZXH2.0模型调用异常】{}", e.getMessage());
            }
//        log.info("模型参数：{}", JSON.toJSONString(analyticParams));
            log.info("【webhookChatChannel】:【{}】：通道名：{},用户参数：{}，模型参数：{}，feedback_id：{},conversation_in:{}",
                    webhookVo.getTs(), botChannel.getName(),
                    params.getJSONObject("env").toJSONString(),
                    params.getJSONObject("env").toJSONString(),
                    params.getString("feedback_id"),
                    params.getString("conversation_id"));
            if (null == result) {
                log.error("【模型调用异常】:时间【{}】：通道名：{},参数：{}", webhookVo.getTs(), botChannel.getName(), params.getString("feedback_id"));
            }
            //3、处理结果
            handleResultChatChannel(result, webhookVo, params);
        }
    }

    private JSONObject handleParamsChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        JSONObject params = new JSONObject();
        // 1、聊天记录
        JSONArray userChats = new JSONArray();
        // 1.1补充最新问题
        JSONObject newQuestion = new JSONObject(2);
        JSONObject msgInput = null;
        newQuestion.put("role", UserChats.ROLE_USER);
        newQuestion.put("content", resolveUserQuestionContent(webhookVo));
        //文件参数
        if (null != webhookVo.getMessages()) {
            if (null != webhookVo.getMessages().getFileUrl()) {
                newQuestion.put("fileUrl", webhookVo.getMessages().getFileUrl());
            }
            if (null != webhookVo.getMessages().getFileType()) {
                newQuestion.put("fileType", webhookVo.getMessages().getFileType());
            }
        }
        if (null != webhookVo.getMsgInput()) {
            msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            newQuestion.putAll(msgInput);
        }
        msgInput = digitalHumanKnowledgeService.mergeBoundZskIntoMsgInput(
                digitalHuman, parseLongIdOrNull(webhookVo.getEnterpriseId()), msgInput);
        if (msgInput != null && !msgInput.isEmpty()) {
            newQuestion.putAll(msgInput);
        }
        // 1.2 创建技能试运行：按技能 state 改写问题并校准 @ 技能 id（技能不存在时保持原流程）
        if (msgInput != null && Boolean.TRUE.equals(msgInput.getBoolean("createSkill"))
            && StringUtils.isNotBlank(webhookVo.getConversationId())) {
            log.info("createSkill is true and conversation_id={}", webhookVo.getConversationId());
            String skillCode = StringUtils.trim(webhookVo.getConversationId());
            if (StringUtils.isNotBlank(skillCode)) {
                SkillSaveRequest detail = functionPortalCreateService.getDetailByCode(skillCode);
                if (detail != null
                    && (FunctionDetailCreateStateEnum.is(detail.getCreateState(), FunctionDetailCreateStateEnum.CREATING)
                    || FunctionDetailCreateStateEnum.is(detail.getCreateState(), FunctionDetailCreateStateEnum.CREATION_FAILED)
                    || FunctionDetailCreateStateEnum.is(detail.getCreateState(), FunctionDetailCreateStateEnum.BASIC_DATA_ONLY))) {
                    Long createSkillSkillId = functionPortalCreateService.resolveCreateSkillSkillId(
                        detail.getDatasetFetchMode());
                    String atSkillId = String.valueOf(createSkillSkillId);
                    msgInput.put("atSkillId", atSkillId);
                    newQuestion.put("atSkillId", atSkillId);
                    String englishName = StringUtils.trimToEmpty(detail.getEnglishName());
                    String createSkillPrompt = "使用技能脚本先处理/workspace/skills/" + englishName
                        + "/skill-meta.json，再读取生成的/workspace/skills/" + englishName
                        + "/Skill.md，分析技能调用条件是否满足，如果满足要求调用python脚本通知服务端技能创建成功，如果不满足要求则提醒用户补充内容";
                    log.info("createSkillPrompt = {}", createSkillPrompt);
                    newQuestion.put("content", createSkillPrompt);
                    webhookVo.setMsgInput(msgInput.toJSONString());
                }
                if (null == detail){
                    log.warn("技能不存在，skillCode={}", skillCode);
                }
            }
        }
        if (!newQuestion.containsKey("userId") && StringUtils.isNotEmpty(webhookVo.getBoId())) {
            newQuestion.put("userId", webhookVo.getBoId());
        }
        // 工具创建等场景前端可不传 datasetToken；user_chats 仍需占位，避免 Agent 运行时判空
        fillBlankDatasetTokenOnUserChat(newQuestion);
        prependSessionContextToUserChats(userChats, webhookVo);
        userChats.add(newQuestion);
        params.put("user_chats",userChats);
        String conversationId = webhookVo.getConversationId();
        //2 skills 数据
        if (digitalHuman.getRoleType().toString().equals(RoleType.ZXH2.getId())) {
            //2.1 获取
            params.put("skills", digitalHumanSkillsService.getHumanAllSkillMetaDataCache(digitalHuman.getId()));
            params.put("function_skills_info", botChannel.getFunctionSkillMetaInfo());
            // 2.3 AI大脑补充的信息
            assembleAiBrainParams(webhookVo, digitalHuman.getId(), params, conversationId, botChannel.getBotId());
        }
        //3 feedback_id callback_api
        params.put("feedback_id", LLMCallback.concatFeedbackId(webhookVo.getConversationId(), webhookVo.getQuestionId()));
        params.put("callback_api", CALLBACK_API);
        params.put("streaming_callback_api", CALLBACK_API);
        //4 conversation_id
        if (null != conversationId) {
            params.put("conversation_id", conversationId);
        }
        //5 agent_data
        JSONObject agentData = new JSONObject(5);
        agentData.put("role_name", digitalHuman.getScenario());
        agentData.put("role_settings", digitalHuman.getDefinition());
        agentData.put("model_name", digitalHuman.getModelName());
        agentData.put("model_type", digitalHuman.getModelType() == null ? 1 : digitalHuman.getModelType());
        agentData.put("temperature", digitalHuman.getTemperature());
        params.put("agent_data", agentData);
        engramMemoryOrchestrator.prepareTurn(webhookVo, agentData, params.getString("feedback_id"));
        //6 知识库 knowledge_base
        List<JSONObject> knowledgeCacheInfoByHumanIdV3 = digitalHumanKnowledgeService.getKnowledgeCacheInfoByHumanIdV3(
                digitalHuman, parseLongIdOrNull(webhookVo.getEnterpriseId()));
        params.put("knowledge_base", knowledgeCacheInfoByHumanIdV3);
        // 6.1 数字人绑定的 MCP 服务配置（含凭据，供 Agent 直连）
        applyMcpServices(params, digitalHuman);
        // 6.2 zsk 知识库
        JSONObject zskKnowledge = ZskMsgInputSupport.buildZskKnowledgePayload(msgInput);
        if (!zskKnowledge.isEmpty()) {
            params.put("zsk_knowledge", zskKnowledge);
        }
        //7 env
        JSONObject authorization = new JSONObject();
        authorization.put("userId", webhookVo.getBoId());
        authorization.put("enterpriseId", webhookVo.getEnterpriseId());
        authorization.put("groupId", webhookVo.getGroupId());
        authorization.put("location_info", webhookVo.getLocationInfo());
        authorization.put("reply_id",webhookVo.getQuestionId()+"_1");
        // env.datasetToken：msgInput 有值透传，否则占位（与 user_chats 策略一致，但只读不回写 msgInput）
        authorization.put("datasetToken", resolveDatasetTokenForEnv(msgInput));
        //专家分析分支 0-不走 1-走 2
        if (null != msgInput) {
            if (msgInput.containsKey("expert_channel")) {
                authorization.put("expert_channel", msgInput.getString("expert_channel"));
            } else {
                authorization.put("expert_channel", "0");
            }
        } else {
            authorization.put("expert_channel", "0");
        }
        authorization.put("location_info", webhookVo.getLocationInfo());
        //场级id
        if (StringUtils.isNotEmpty(webhookVo.getFactoryId()) && null != webhookVo.getSystems()) {
            String factoryKey = webhookVo.getFactoryKey();
            if (!SPRING_PROFILES_ACTIVE.equals("pro") && "pigFarmId".equals(factoryKey)) {
                authorization.put(factoryKey, DEFAULT_PIG_FARM_ID);
            } else {
                authorization.put(factoryKey, webhookVo.getFactoryId());
            }
        }
        log.info("会话 authorization：----->【{}】", authorization.toJSONString());
        params.put("env", authorization);
        applyChannelExtConfig(params, botChannel);
        //8 专家思路 expert_mindset
        JSONObject expertMindset = digitalExpertMindsetService.getExpertMindsetMetaDataCacheListByHumanId(digitalHuman.getId());
        params.put("expert_mindset", expertMindset);
        // 缓存认证数据参数 用户参数authorization key= feedback_id 有效时长10分钟 模型消息回调处取用
        log.info("缓存认证数据参数,key:【{}】,value:【{}】", params.getString("feedback_id"), authorization);
        redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + params.getString("feedback_id"), authorization, 10, TimeUnit.MINUTES);
        // 缓存feedback_id 和boId
        cacheFeedbackIdAndBoId(webhookVo, params);
        return params;
    }

    /**
     * 处理返回结果
     *
     * @param result    回复
     * @param webhookVo 参数
     */
    public void handleResultChatChannel(String result, WebhookVo webhookVo, JSONObject params) {
        log.info("【猪小慧2.0模型】返回结果：{}", result);
        SSEChannel sseChannel = SSEChannel.getChannel(webhookVo.getSseChannel());
        if (StringUtils.isNotEmpty(result)) {
            JSONObject response = JSONObject.parseObject(result);
            if (response.getIntValue("code") != 0) {
                runNextFinish(webhookVo, ERROR_CONTENT, sseChannel);
            } else {
                String conversationId = response.getJSONObject("data").getString("conversation_id");
                if (null == conversationId) {
                    runNextFinish(webhookVo, ERROR_CONTENT, sseChannel);
                } else {
                    redisCache.setCacheObject(RedisConstants.getZxh2ConversationIdByRoundIdKey(webhookVo.getConversationId()), conversationId, 10, TimeUnit.MINUTES);
                }
            }
        } else {
            runNextFinish(webhookVo, ERROR_CONTENT, sseChannel);
        }
    }

    /**
     * 全量模型参数写入独立 llm-params 日志；主日志保留索引与关键关联字段便于检索。
     */
    private void logZxh2ModelParams(String scene, JSONObject params, BotChannel botChannel) {
        String paramsJson = params.toJSONString();
        String feedbackId = params.getString("feedback_id");
        String conversationId = params.getString("conversation_id");
        JSONObject env = params.getJSONObject("env");
        JSONArray userChats = params.getJSONArray("user_chats");
        String envJson = env != null ? env.toJSONString() : "";
        String userChatsJson = userChats != null ? userChats.toJSONString() : "";
        String channelSummary = summarizeBotChannelForLog(botChannel);
        LLM_PARAMS_LOG.info("【ZXH2.0 请求参数】[{}]feedback_id={} conversation_id={} channel={} params={}",
                scene, feedbackId, conversationId, channelSummary, paramsJson);
        log.info("【ZXH2.0】[{}]模型参数详见 llm-params.log，feedback_id={}，conversation_id={}，channel={}，env={}，user_chats={}，size={}B",
                scene, feedbackId, conversationId, channelSummary, envJson, userChatsJson, paramsJson.length());
    }

    /** 日志用通道摘要，不含 appKey、authValue 等敏感字段 */
    private static String summarizeBotChannelForLog(BotChannel botChannel) {
        if (botChannel == null) {
            return "";
        }
        JSONObject summary = new JSONObject(8);
        summary.put("botId", botChannel.getBotId());
        summary.put("name", botChannel.getName());
        summary.put("host", botChannel.getHost());
        summary.put("path", botChannel.getPath());
        summary.put("responseMode", botChannel.getResponseMode());
        summary.put("roleType", botChannel.getRoleType());
        summary.put("modelName", botChannel.getModelName());
        return summary.toJSONString();
    }

    private void cacheFeedbackIdAndBoId(WebhookVo webhookVo, JSONObject params) {
        try {
            if (null == webhookVo || StringUtils.isBlank(webhookVo.getBoId())) {
                return;
            }
            redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_BO_ID + params.getString("feedback_id"), webhookVo.getBoId(), 1L, TimeUnit.HOURS);
        } catch (Exception e) {
            log.error("cacheFeedbackIdAndBoId() error msg:【{}】", e.getMessage());
        }
    }

    private JSONObject buildSkills(JSONArray skills) {
        JSONObject res = new JSONObject();
        if (null == skills || skills.isEmpty()) {
            return res;
        }
        HashSet<String> skillTypeSet = HashSet.newHashSet(10);
        Map<String, JSONArray> skillMap = new HashMap<>();
        for (int i = 0; i < skills.size(); i++) {
            JSONObject item = skills.getJSONObject(i);
            String skillType = item.getString("skill_type");
            if (null == skillType) {
                continue;
            }
            if (skillMap.containsKey(skillType)) {
                skillMap.get(skillType).add(item);
            } else {
                JSONArray list = new JSONArray(skills.size());
                list.add(item);
                skillMap.put(skillType, list);
            }
        }
        for (Map.Entry<String, JSONArray> entry : skillMap.entrySet()) {
            skillTypeSet.add(entry.getKey());
            res.put(entry.getKey(), entry.getValue());
        }
        res.put("type_of_skill", skillTypeSet.stream().toList());
        return res;
    }

    private void prependSessionContextToUserChats(JSONArray userChats, WebhookVo webhookVo) {
        try {
            JSONArray sessionPrefix = conversationSessionContextService.buildUserChatsPrefix(webhookVo);
            if (sessionPrefix == null || sessionPrefix.isEmpty()) {
                return;
            }
            for (int i = 0; i < sessionPrefix.size(); i++) {
                userChats.add(sessionPrefix.get(i));
            }
        } catch (Exception e) {
            log.warn("[session-context] inject skipped, conversationId={}, questionId={}, msg={}",
                    webhookVo == null ? null : webhookVo.getConversationId(),
                    webhookVo == null ? null : webhookVo.getQuestionId(),
                    e.getMessage());
        }
    }

    /**
     * 解析下发给 Agent {@code env/authorization} 的 datasetToken。
     * <p>msgInput 有非空值则透传；缺失或空串则返回占位 JWT（仅满足三段式形态校验，非真实 STS）。
     * 本方法不修改 msgInput，与 {@link #fillBlankDatasetTokenOnUserChat} 职责分离。
     */
    private static String resolveDatasetTokenForEnv(JSONObject msgInput) {
        if (msgInput != null && !msgInput.isEmpty()) {
            String token = msgInput.getString("datasetToken");
            if (StringUtils.isNotBlank(token)) {
                return token;
            }
        }
        return PLACEHOLDER_DATASET_TOKEN;
    }

    /**
     * 写入 {@code user_chats[]} 单条消息上的 datasetToken 占位。
     * <p>前端工具创建可不传该字段；Agent 会从 user_chats / req.json 读取，空串会导致运行时校验失败，
     * 故在入参缺失或为空时就地写入 {@link #PLACEHOLDER_DATASET_TOKEN}。
     */
    private static void fillBlankDatasetTokenOnUserChat(JSONObject userChat) {
        if (userChat == null) {
            return;
        }
        if (StringUtils.isBlank(userChat.getString("datasetToken"))) {
            userChat.put("datasetToken", PLACEHOLDER_DATASET_TOKEN);
        }
    }

    private static String resolveUserQuestionContent(WebhookVo webhookVo) {
        if (webhookVo == null || webhookVo.getMessages() == null || webhookVo.getMessages().getTitle() == null) {
            return "";
        }
        return webhookVo.getMessages().getTitle();
    }
}
