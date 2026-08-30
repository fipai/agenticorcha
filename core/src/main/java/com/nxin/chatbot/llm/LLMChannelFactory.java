package com.nxin.chatbot.llm;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanData;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.enums.ResourceBindTypeEnum;
import com.nxin.chatbot.digital.service.AsyncDigitalHumanService;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.dto.MsgInputRouteOutcome;
import com.nxin.chatbot.llm.dto.SkillChannelResolve;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.llm.service.channel.*;
import com.nxin.chatbot.llm.support.ManageChatModelFallbackSupport;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;
import com.nxin.chatbot.llm.support.SkillChannelRouteSupport;
import com.nxin.chatbot.llm.support.SkillRouteEnrichmentSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.enums.SSEChannel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

import java.util.Set;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class LLMChannelFactory {
    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private BotChannelService botChannelService;
    @Resource
    private AsyncDigitalHumanService asyncDigitalHumanService;
    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private AnswerChannel answerChannel;
    @Resource
    private AnalyticChannel analyticChannel;
    @Resource
    private RasaChannel rasaChannel;
    @Resource
    private DifyChannel difyChannel;
    @Resource
    private KimiChannel kimiChannel;
    @Resource
    private ReportChannel reportChannel;
    @Resource
    private Zxh2Channel zxh2Channel;
    @Resource
    @Qualifier("douBaoChannel")
    private LLMChannel douBaoChannel;
    @Resource
    @Qualifier("openClawChannel")
    private OpenClawChannel openClawChannel;
    @Resource
    @Qualifier("clawAgentChannel")
    private ClawAgentChannel clawAgentChannel;
    @Resource
    @Qualifier("fastChannel")
    private FastChannel fastChannel;
    @Resource
    private FunctionAIBrainService functionAIBrainService;
    @Resource
    private DigitalHumanChannelService digitalHumanChannelService;
    @Resource
    private FunctionPortalCreateService functionPortalCreateService;
    @Resource
    private SkillChannelRouteSupport skillChannelRouteSupport;
    @Resource
    private SkillRouteEnrichmentSupport skillRouteEnrichmentSupport;
    @Resource
    private ManageChatModelFallbackSupport manageChatModelFallbackSupport;


    public LLMChannelAndData createLLMChannel(WebhookVo webhookVo) {
        //1、获取数字人
        DigitalHuman digitalHuman;
        if (webhookVo.getType() == 3) {
            digitalHuman = digitalHumanService.getPortalDigitalHumanByCode(webhookVo.getCode());
        } else {
            digitalHuman = digitalHumanService.getDigitalHumanCacheByAccountId(Long.parseLong(webhookVo.getCode()));
        }
        if (null == digitalHuman) {
            log.info("【数字人异常】 未获取数字人信息,digitalHuman:[{}]", digitalHuman);
            return new LLMChannelAndData("抱歉，未获取数字人信息！，不能回答您的问题");
        }
        Long resolvedDefaultBotId = digitalHumanChannelService.resolveDefaultBotId(
                digitalHuman.getId(), digitalHuman.getBotId());
        if (null == resolvedDefaultBotId || resolvedDefaultBotId <= 0) {
            log.info("【数字人异常】 未配置默认通道,humanId:[{}]", digitalHuman.getId());
            return new LLMChannelAndData("抱歉，此数字人未配置通道！请稍后再试！");
        }
        webhookVo.setCaptionShow(digitalHuman.getCaptionShow());
        DigitalHuman curHuman = digitalHuman;
        // 1.2 增加数字人聊天计数 2023-8-31
        asyncDigitalHumanService.addChatNumByHumanId(new DigitalHumanData(digitalHuman.getId(), 1L));
        asyncDigitalHumanService.cacheUserChatDigitalHuman(webhookVo, digitalHuman);
        //2、获取通道配置
        BotChannel botChannel = null;
        ChannelRouteReason routeReason = ChannelRouteReason.HUMAN_DEFAULT;
        FunctionDetail resolvedSkill = null;
        if (null == webhookVo.getMsgInput()) {
            botChannel = botChannelService.getBotChannelCache(
                    digitalHumanChannelService.resolveDefaultBotId(curHuman.getId(), curHuman.getBotId()));
        } else {
            JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            MsgInputRouteOutcome routeOutcome = resolveMsgInputRoute(webhookVo, msgInput, digitalHuman);
            if (routeOutcome.immediateReturn() != null) {
                return routeOutcome.immediateReturn();
            }
            botChannel = routeOutcome.botChannel();
            curHuman = routeOutcome.curHuman() != null ? routeOutcome.curHuman() : curHuman;
            routeReason = routeOutcome.routeReason();
            resolvedSkill = routeOutcome.resolvedSkill();
        }
        if (null == botChannel) {
            log.info("【通道异常】 未获取通道信息");
            return new LLMChannelAndData("抱歉，此数字人通道异常！请尝试与其他数字人交流！");
        }
        digitalHumanChannelService.applyRouteConfig(curHuman.getId(), botChannel.getBotId(), curHuman, botChannel);
        // 如果是管理端 切换成配置的模型
        manageChatModelFallbackSupport.applyIfNeeded(webhookVo, curHuman, botChannel);
        ResolvedChannelSupport.apply(webhookVo, botChannel, routeReason, resolvedSkill);
        log.info("title:{},userId:{}获取到的通道为{} channelSource={} botId={} routeReason={} skillId={}",
                webhookVo.getMessages().getTitle(), webhookVo.getBoId(), botChannel,
                webhookVo.getChannelSource(), webhookVo.getResolvedBotId(),
                webhookVo.getChannelRouteReason(), webhookVo.getResolvedSkillId());
        // 缓存feedback_id 与 数字人code 1小时  2024-09-24  2025-02-22 修改
        //@数字人 使用附属数字人code  非@数字人 使用主数字人code
        setHumanCodeAndSSEChannelCacheByFeedbackIdKey(webhookVo, curHuman);
        //3、返回通道
        if (RoleType.ANSWER.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(answerChannel, botChannel, curHuman);
        }
        if (RoleType.ANALYTIC.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(analyticChannel, botChannel, curHuman);
        }
        if (RoleType.RASA.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(rasaChannel, botChannel, curHuman);
        }
        if (RoleType.DIFY.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(difyChannel, botChannel, curHuman);
        }
        if (RoleType.KIMI.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(kimiChannel, botChannel, curHuman);
        }
        if (RoleType.REPORT.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(reportChannel, botChannel, curHuman);
        }
        if (RoleType.ZXH2.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(zxh2Channel, botChannel, curHuman);
        }
        if (RoleType.DOUBAO.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(douBaoChannel, botChannel, curHuman);
        }
        if (RoleType.OPENCLAW.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(openClawChannel, botChannel, curHuman);
        }
        if (RoleType.CLAWAGENT.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(clawAgentChannel, botChannel, curHuman);
        }
        if (RoleType.FAST_CHANNEL.getId().equals(botChannel.getRoleType().toString())) {
            return new LLMChannelAndData(fastChannel, botChannel, curHuman);
        }

        //默认
        return new LLMChannelAndData(answerChannel, botChannel, curHuman);
    }

    /**
     * msgInput 通道路由主链：定时任务 → ai_brain → functionCode → humanCode → channelId → botId → 默认。
     */
    private MsgInputRouteOutcome resolveMsgInputRoute(WebhookVo webhookVo, JSONObject msgInput, DigitalHuman sessionHuman) {
        DigitalHuman curHuman = skillChannelRouteSupport.resolveCurHuman(msgInput, sessionHuman);

        if (SkillChannelRouteSupport.isScheduleTask(webhookVo)) {
            return resolveScheduleRoute(webhookVo, msgInput, curHuman);
        }

        if (isAiBrainSkillPath(msgInput)) {
            MsgInputRouteOutcome aiBrainOutcome = resolveAiBrainRoute(webhookVo, msgInput, curHuman);
            if (!aiBrainOutcome.continueFollowingBranches()) {
                return aiBrainOutcome;
            }
            curHuman = aiBrainOutcome.curHuman() != null ? aiBrainOutcome.curHuman() : curHuman;
        }

        if (msgInput.containsKey("functionCode")) {
            return resolveFunctionCodeRoute(webhookVo, msgInput, curHuman);
        }

        if (msgInput.containsKey("humanCode")) {
            return resolveHumanCodeRoute(msgInput, curHuman);
        }

        if (msgInput.containsKey("channelId")
                && StringUtils.isNotEmpty(msgInput.getString("channelId"))
                && msgInput.getLong("channelId") > 0) {
            SkillChannelResolve resolved = skillChannelRouteSupport.resolveStandaloneChannelId(msgInput, curHuman);
            if (resolved.botChannel() != null) {
                return MsgInputRouteOutcome.success(resolved.botChannel(), curHuman, resolved.routeReason(), null);
            }
        }

        if (msgInput.containsKey("botId")
                && StringUtils.isNotEmpty(msgInput.getString("botId"))
                && msgInput.getLong("botId") > 0) {
            BotChannel explicitBot = botChannelService.getBotChannelCache(msgInput.getLong("botId"));
            if (explicitBot != null) {
                return MsgInputRouteOutcome.success(explicitBot, curHuman, ChannelRouteReason.MSG_BOT_ID, null);
            }
        }

        SkillChannelResolve defaultRoute = skillChannelRouteSupport.resolveHumanDefault(curHuman);
        if (defaultRoute.botChannel() != null) {
            return MsgInputRouteOutcome.success(
                    defaultRoute.botChannel(), curHuman, defaultRoute.routeReason(), null);
        }
        return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此数字人通道异常！请尝试与其他数字人交流！"));
    }

    private MsgInputRouteOutcome resolveScheduleRoute(WebhookVo webhookVo, JSONObject msgInput, DigitalHuman curHuman) {
        FunctionDetail skill = resolveSkillFromMsgInput(msgInput);
        if (skill == null) {
            log.info("【定时任务】无技能配置，降级数字人默认通道, humanCode={}, msgInput={}",
                    curHuman != null ? curHuman.getCode() : webhookVo.getCode(), msgInput);
            SkillChannelResolve defaultRoute = skillChannelRouteSupport.resolveHumanDefault(curHuman);
            if (defaultRoute.botChannel() == null) {
                log.warn("【定时任务】数字人未配置默认通道, humanCode={}",
                        curHuman != null ? curHuman.getCode() : webhookVo.getCode());
                return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此数字人未配置通道！请稍后再试！"));
            }
            return MsgInputRouteOutcome.success(
                    defaultRoute.botChannel(), curHuman, defaultRoute.routeReason(), null);
        }
        SkillChannelResolve resolved = skillChannelRouteSupport.resolveSchedule(skill);
        if (resolved.botChannel() == null) {
            log.info("【定时任务】技能{}未绑定通道", skill.getName());
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，技能未绑定通道，定时任务无法执行！"));
        }
        skillRouteEnrichmentSupport.applyRoleDefinition(curHuman, skill);
        skillRouteEnrichmentSupport.applySkillRuntime(webhookVo, resolved.botChannel(), skill, msgInput.getString("datasetToken"));
        return MsgInputRouteOutcome.success(resolved.botChannel(), curHuman, resolved.routeReason(), skill);
    }

    private MsgInputRouteOutcome resolveAiBrainRoute(WebhookVo webhookVo, JSONObject msgInput, DigitalHuman curHuman) {
        boolean createSkill = Boolean.TRUE.equals(msgInput.getBoolean("createSkill"));
        if (createSkill && StringUtils.isBlank(msgInput.getString("atSkillId"))) {
            Long createSkillSkillId = functionPortalCreateService.resolveCreateSkillSkillId(
                resolveDatasetFetchModeForCreateSkill(webhookVo));
            String atSkillId = String.valueOf(createSkillSkillId);
            msgInput.put("atSkillId", atSkillId);
            webhookVo.setMsgInput(msgInput.toJSONString());
            log.info("createSkill 回填 atSkillId={}", atSkillId);
        }
        String atSkillId = msgInput.getString("atSkillId");
        if (!createSkill && StringUtils.isBlank(atSkillId)) {
            log.warn("ai_brain 路径 atSkillId 为空，继续后续分支");
            return MsgInputRouteOutcome.continueChain();
        }

        FunctionDetail skillForRuntime;
        SkillChannelResolve resolved;
        if (createSkill) {
            Long createSkillSkillId = functionPortalCreateService.resolveCreateSkillSkillId(
                resolveDatasetFetchModeForCreateSkill(webhookVo));
            FunctionDetail createTemplate = functionDetailService.selectById(createSkillSkillId);
            resolved = skillChannelRouteSupport.resolveCreateSkill(createTemplate);
            skillForRuntime = functionDetailService.selectById(Long.parseLong(atSkillId.trim()));
            if (skillForRuntime == null) {
                skillForRuntime = createTemplate;
            }
        } else {
            skillForRuntime = functionDetailService.selectById(Long.parseLong(atSkillId.trim()));
            if (skillForRuntime == null) {
                log.warn("没有查询到对应的技能：{}", atSkillId);
                return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，数字人没有此项技能！请尝试其他技能！"));
            }
            // 数据集类技能权限校验暂不启用，恢复时取消下行注释
            // LLMChannelAndData datasetDenied = denyIfDatasetSkillNotPermitted(webhookVo, msgInput, skillForRuntime);
            // if (datasetDenied != null) {
            //     return MsgInputRouteOutcome.fail(datasetDenied);
            // }
            resolved = skillChannelRouteSupport.resolveAiBrain(msgInput, curHuman, skillForRuntime);
        }

        if (resolved.botChannel() == null) {
            log.info("【数字人】技能{}未绑定通道", skillForRuntime != null ? skillForRuntime.getName() : atSkillId);
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此技能功能待完善！请尝试其他技能！"));
        }
        skillRouteEnrichmentSupport.applyRoleDefinition(curHuman, skillForRuntime);
        skillRouteEnrichmentSupport.applySkillRuntime(
                webhookVo, resolved.botChannel(), skillForRuntime, msgInput.getString("datasetToken"));
        return MsgInputRouteOutcome.success(resolved.botChannel(), curHuman, resolved.routeReason(), skillForRuntime);
    }

    private MsgInputRouteOutcome resolveFunctionCodeRoute(WebhookVo webhookVo, JSONObject msgInput, DigitalHuman curHuman) {
        String functionCode = msgInput.getString("functionCode");
        FunctionDetail functionDetail = functionDetailService.selectByCode(functionCode);
        if (functionDetail == null) {
            log.warn("【技能异常】无此技能--->{}", functionCode);
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，没有此项技能！请尝试其他技能！"));
        }
        log.info("功能：{}已绑定通道：{}", functionCode, functionDetail.getChannelId());
        // 数据集类技能权限校验暂不启用，恢复时取消下行注释
        // LLMChannelAndData datasetDenied = denyIfDatasetSkillNotPermitted(webhookVo, msgInput, functionDetail);
        // if (datasetDenied != null) {
        //     return MsgInputRouteOutcome.fail(datasetDenied);
        // }
        SkillChannelResolve resolved = skillChannelRouteSupport.resolveFunctionCode(msgInput, curHuman, functionDetail);
        if (resolved.botChannel() == null) {
            log.info("【数字人技能】技能{}未绑定通道", functionDetail.getName());
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此技能功能待完善！请尝试其他技能！"));
        }
        skillRouteEnrichmentSupport.applyRoleDefinition(curHuman, functionDetail);
        skillRouteEnrichmentSupport.applySkillRuntime(webhookVo, resolved.botChannel(), functionDetail, null);
        return MsgInputRouteOutcome.success(resolved.botChannel(), curHuman, resolved.routeReason(), functionDetail);
    }

    private MsgInputRouteOutcome resolveHumanCodeRoute(JSONObject msgInput, DigitalHuman curHuman) {
        String humanCode = msgInput.getString("humanCode");
        DigitalHuman humanExist = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
        if (humanExist == null) {
            log.info("【数字人工能】附属数字人不存在，{}", humanCode);
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此数字人功能待完善！请尝试与其他数字人交流！"));
        }
        curHuman = humanExist;
        SkillChannelResolve resolved = skillChannelRouteSupport.resolveHumanDefault(curHuman);
        if (resolved.botChannel() == null) {
            log.info("【数字人工能】数字人{}未绑定通道", humanExist.getName());
            return MsgInputRouteOutcome.fail(new LLMChannelAndData("抱歉，此数字人功能待完善！请尝试数字人！"));
        }
        return MsgInputRouteOutcome.success(resolved.botChannel(), curHuman, ChannelRouteReason.MSG_HUMAN_CODE, null);
    }

    private FunctionDetail resolveSkillFromMsgInput(JSONObject msgInput) {
        if (msgInput.containsKey("atSkillId") && StringUtils.isNotBlank(msgInput.getString("atSkillId"))) {
            return functionDetailService.selectById(Long.parseLong(msgInput.getString("atSkillId").trim()));
        }
        if (msgInput.containsKey("functionCode") && StringUtils.isNotBlank(msgInput.getString("functionCode"))) {
            return functionDetailService.selectByCode(msgInput.getString("functionCode"));
        }
        return null;
    }

    private static boolean isAiBrainSkillPath(JSONObject msgInput) {
        return msgInput.containsKey("sourceKey")
                && FunctionCategoryEnum.AI_BRAIN.getCode().equals(msgInput.getString("sourceKey"))
                && (msgInput.containsKey("atSkillId") || Boolean.TRUE.equals(msgInput.getBoolean("createSkill")));
    }

    /**
     * 设置humanCode缓存
     * @param webhookVo  webhookVo
     * @param digitalHuman digitalHuman
     */
    private void setHumanCodeAndSSEChannelCacheByFeedbackIdKey(WebhookVo webhookVo, DigitalHuman digitalHuman){
        // 1、设置sseChannel
        String sseChannel = getSSEChannel(webhookVo);
        webhookVo.setSseChannel(sseChannel);
        webhookVo.setHumanCode(digitalHuman.getCode());
        String key = RedisConstants.getFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId()));
        String value = digitalHuman.getCode()+'#'+sseChannel;
        redisCache.setCacheObject(key , value, 1, TimeUnit.HOURS);
        log.info("[humanCode#ssechannel缓存--->存]-key={}-value={}", key, value);
    }

    private static String getSSEChannel(WebhookVo webhookVo) {
        //1、智农通消息推送
        String sseChannel = SSEChannel.BYPASS.getId();
        //2、chat_bot消息推送
        if (webhookVo.getMessageChannel().equals(MessageChannel.CHAT_BOT.getCode())) {
            sseChannel = SSEChannel.CHAT_BOT.getId();
        }
        //3、 旁路消息推送
        if (webhookVo.getMessageChannel().equals(MessageChannel.ZNT.getCode())) {
//            if (digitalHuman.getFlowReply()) {
//                if (botChannel.getResponseMode().equals(ResponseMode.STREAMING.getCode()) || botChannel.getResponseMode().equals(ResponseMode.STREAMING_CALL_BACK.getCode())) {
//                    sseChannel = SSEChannel.BYPASS.getId();
//                }
//            }
            sseChannel = SSEChannel.BYPASS.getId();
        }
        return sseChannel;
    }

    /**
     * {@code resource_bind_type} 为 DATASET_ONLY 时，校验当前用户是否具备该技能。
     * 口径与门户 {@link FunctionAIBrainService#getPortalGeneralSkillsFunctionIds}、
     * {@code Zxh2Channel#resolveGeneralSkillsFunctionIds} 一致（企业树∩订阅或权限中心 + 自建 + 默认技能）。
     * {@code function_detail.resource_bind_type} 为 3（工具+数据集预留）时暂不校验。
     *
     * @return null 表示通过；否则为须直接返回前端的错误封装
     */
    @SuppressWarnings("unused")
    private LLMChannelAndData denyIfDatasetSkillNotPermitted(WebhookVo webhookVo, JSONObject msgInput,
            FunctionDetail functionDetail) {
        int resolvedBindType = ResourceBindTypeEnum.resolveResourceBindType(functionDetail.getResourceBindType());
        if (ResourceBindTypeEnum.DATASET_ONLY.getCode() != resolvedBindType) {
            log.info("数据集类技能权限校验 resource_bind_type 不为 DATASET_ONLY, functionCode={}, functionId={}",
                functionDetail.getCode(), functionDetail.getId());
            return null;
        }
        String boIdStr = webhookVo.getBoId();
        String groupIdStr = webhookVo.getGroupId();
        if (StringUtils.isBlank(boIdStr) || StringUtils.isBlank(groupIdStr)) {
            log.warn("数据集类技能权限校验缺少 boId/groupId, functionCode={}, functionId={}",
                functionDetail.getCode(), functionDetail.getId());
            return null;
        }
        long userId = Long.parseLong(boIdStr.trim());
        long groupId = Long.parseLong(groupIdStr.trim());
        Long enterpriseId = parseLongIdOrNull(webhookVo.getEnterpriseId());
        Boolean isFarm = msgInput != null && msgInput.containsKey("isFarm") ? msgInput.getBoolean("isFarm") : null;
        Set<Long> permittedIds = functionAIBrainService.getPortalGeneralSkillsFunctionIds(
            userId, groupId, enterpriseId, isFarm, true, FunctionVersionTypeEnum.STANDARD.getCode());
        if (permittedIds.contains(functionDetail.getId())) {
            return null;
        }
        log.warn("数据集类技能未在门户可用技能集合内, userId={}, groupId={}, enterpriseId={}, functionId={}, functionCode={}",
            userId, groupId, enterpriseId, functionDetail.getId(), functionDetail.getCode());
        return new LLMChannelAndData("抱歉，您暂无使用该技能的权限！");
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

    /** 创建技能试运行：conversationId 为技能 code，据此读取 {@code dataset_fetch_mode}。 */
    private Integer resolveDatasetFetchModeForCreateSkill(WebhookVo webhookVo) {
        String skillCode = StringUtils.trim(webhookVo.getConversationId());
        if (StringUtils.isBlank(skillCode)) {
            return null;
        }
        FunctionDetail detail = functionDetailService.selectByCode(skillCode);
        return detail != null ? detail.getDatasetFetchMode() : null;
    }
}
