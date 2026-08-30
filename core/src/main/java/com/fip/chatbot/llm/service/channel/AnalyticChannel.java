package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.common.properties.DsjApiProperties;
import com.nxin.chatbot.common.properties.GatewayQlwProperties;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.KnowledgeBaseDTO;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.llm.domain.*;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.llm.service.ChatHistoryService;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.nxin.common.constants.Constants.DEFAULT_PIG_FARM_ID;
import static com.nxin.common.constants.Constants.SPRING_PROFILES_ACTIVE;

/**
 * 分析型-通道-猪小慧1.0
 * 弃用 2025-01-01 slj
 * @author slj
 * @date 2023/08/25 09:48
 **/
@Service
@Slf4j
@Deprecated
public class AnalyticChannel extends AbstractChannel implements LLMChannel {


    public static final String CALLBACK_API = ConfigService.getAppConfig().getProperty("app.callbackApi", "https://chatapi.t.nxin.com/api/portal/v1/llm/qa/callback");
    public static final JSONObject LLM_PARAMS = ElasticSearchUtil.getInstance().GetRequestFormats("json/llmParams.json");


    /**
     * pig_farm
     * nxin_knowledge
     * fragmented_knowledge
     * reference_links
     * pig_disease
     */
//    public static final List<String> knowledge = List.of("pig_farm", "nxin_knowledge", "fragmented_knowledge", "table_links", "pig_disease");
    @Resource
    private DsjApiProperties dsjApiProperties;
    @Resource
    private GatewayQlwProperties gatewayQlwProperties;
    @Resource
    private ChatHistoryService chatHistoryService;
    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;
    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;
    @Resource
    private RedisCache redisCache;


    /**
     * 核心：会话接口
     *
     * @param webhookVo 参数
     * @return 聊天返回
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        //1、组合参数
        AnalyticParams analyticParams = handleParams(webhookVo, digitalHuman);
        //2、发送请求
        String host = botChannel.getHost();
        String path = botChannel.getPath();
        String result = HttpClientService.doPostJson(host + path, null, JSON.toJSONString(analyticParams));
//        log.info("模型参数：{}", JSON.toJSONString(analyticParams));
        log.info("【webhook】:【{}】：通道名：{},用户参数：{}，模型参数：{}，feedback_id：{}",
                webhookVo.getTs(), botChannel.getName(),
                analyticParams.getParams().getAuthorization(),
                analyticParams.getParams().getModel_name(),
                analyticParams.getParams().getFeedback_id());
        if (null == result) {
            log.error("【模型调用异常】:时间【{}】：通道名：{},参数：{}", webhookVo.getTs(), botChannel.getName(), analyticParams.getParams().getFeedback_id());
        }
        //3、组合结果
        List<ReplyData> res = handleResult(result, webhookVo);
        return SysResult.success(res);
    }

    /**
     * 处理返回结果
     *
     * @param result    回复
     * @param webhookVo 参数
     * @return 结果
     */
    public List<ReplyData> handleResult(String result, WebhookVo webhookVo) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject custom = getCustoms(webhookVo);
        replyData.setCustoms(custom);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        replyData.setText("模型开始生成中....");
        if (StringUtils.isNotEmpty(result)) {
//            AnalyticResult analyticResult = JSONObject.parseObject(result, AnalyticResult.class);
//            replyData.setText(analyticResult.getResult());
        } else {
            replyData.setText("模型正在努力生成.....请稍后在试！");
            replyData.setType(CallbackType.REPLY.getCode());
        }
        res.add(replyData);
        return res;
    }

    private AnalyticParams handleParams(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        AnalyticParams analyticParams = new AnalyticParams();
        Params params = new Params();
        // 1、聊天记录
        JSONArray userChats = chatHistoryService.getAnalysisChatHistoryByMessageRound(webhookVo.getMessageRound());
        // 补充最新问题
        JSONObject newQuestion = new JSONObject(2);
        newQuestion.put("role", UserChats.ROLE_USER);
        newQuestion.put("content", webhookVo.getMessages().getTitle());
        userChats.add(newQuestion);
//        userChats.add(new UserChats(UserChats.ROLE_USER, webhookVo.getMessages().getTitle()));

        // 2、猪场数据
        //测试环境
//        JSONObject homeData = LLM_PARAMS.getJSONObject("homeData");
//        if ("pro".equals(MODEL_REPLY)) {
//            //生产环境
//            homeData = handlePigFarmData(webhookVo);
//        }
        //2.2 skills-api 数据  分析型
        if (digitalHuman.getRoleType().toString().equals(RoleType.ANALYTIC.getId())) {
            JSONArray skillsApiMeta = digitalHumanSkillsService.getSkillsApiMetaDataCacheListByHumanId(digitalHuman.getId());
            params.setSkills(skillsApiMeta);
        }
        // 3、组合数据
        params.setRole_name(digitalHuman.getScenario());
        params.setModel_name(digitalHuman.getModelName());
        params.setTemperature(digitalHuman.getTemperature());
        KnowledgeBaseDTO knowledgeBaseDTO = digitalHumanKnowledgeService.getKnowledgeCacheInfoByHumanId(digitalHuman.getId());
        if (knowledgeBaseDTO == null) {
            params.setKnowledge(new ArrayList<>());
        }else {
            params.setKnowledge(knowledgeBaseDTO.getNameList());
        }
        String logicData = digitalHuman.getLogicData();
        // agent 数据整理
        if (StringUtils.isNotEmpty(logicData)) {
            //动态-取数字人配置
            JSONObject ag = JSONObject.parseObject(logicData);
            String ms = digitalHuman.getDefinition();
            ag.put("custom_notes", ms);
            params.setAgent_data(ag);
        } else {
            //默认
            JSONObject ag = LLM_PARAMS.getJSONObject("agentData");
            params.setAgent_data(ag);
        }
        //判断开启模板回复 拼接 回调字符串
        String questionId = StringUtils.isEmpty(webhookVo.getQuestionId()) ? Constants.ZERO_STR : webhookVo.getQuestionId();
        params.setFeedback_id(LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), questionId));
        params.setCallback_api(CALLBACK_API);
        JSONObject authorization = new JSONObject();
        authorization.put("userId", webhookVo.getBoId());
        authorization.put("enterpriseId", webhookVo.getEnterpriseId());
        authorization.put("groupId", webhookVo.getGroupId());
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
        params.setAuthorization(authorization);
        // 缓存认证数据参数 用户参数authorization key= feedback_id 有效时长10分钟 模型消息回调处取用
        log.info("缓存认证数据参数,key:【{}】,value:【{}】", params.getFeedback_id(), authorization);
        redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + params.getFeedback_id(), authorization, 10, TimeUnit.MINUTES);
        // 缓存feedback_id 和boId
        cacheFeedbackIdAndBoId(webhookVo, params);
        analyticParams.setParams(params);
        analyticParams.setUser_chats(userChats);
        return analyticParams;
    }

    private void cacheFeedbackIdAndBoId(WebhookVo webhookVo, Params params) {
        try {
            if (null == webhookVo || StringUtils.isBlank(webhookVo.getBoId())) {
                return;
            }
            redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_BO_ID + params.getFeedback_id(), webhookVo.getBoId(), 1L, TimeUnit.HOURS);
        } catch (RuntimeException e) {
            log.error("cacheFeedbackIdAndBoId() error msg:【{}】", e.getMessage());
        }
    }

    /**
     * 获取猪场数据
     *
     * @param webhookVo 参数
     * @return 猪场数据
     */
    @Deprecated
    public JSONObject handlePigFarmData(WebhookVo webhookVo) {
        List<PermissionPigFarm> list = gatewayQlwProperties.getPermissionPigFarmList(webhookVo.getBoId(), "0", null);
        if (!list.isEmpty()) {
            String ids = list.stream().map(PermissionPigFarm::getFarmId).collect(Collectors.joining(","));
            return dsjApiProperties.getPigFarmData(ids);
        }
        return new JSONObject();
    }

    /**
     * 2 核心接口-chatbot 通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        log.info(this.getClass().getName());
    }
}
