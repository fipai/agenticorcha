package com.nxin.chatbot.sensitiveWord.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.moderation.ModerationResult;
import com.nxin.chatbot.common.utils.moderation.UserContentModerationUtil;
import com.nxin.chatbot.common.utils.uuid.ContentUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.digital.dao.SensitiveWordCheckResultDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SensitiveWordCheckResult;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sensitiveWord.domain.param.SensitiveWordStatisticParam;
import com.nxin.chatbot.sensitiveWord.service.AsyncSensitiveWordPersistService;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.sensitiveWord.support.ModerationRuntimeFlags;
import com.nxin.chatbot.sensitiveWord.support.QuestionModerationOutcome;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordStatisticVo;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordTotalStatisticVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 敏感词与内容审核服务实现。
 * <p>
 * 审核策略由 Apollo {@code moderation.config} 提供，经 {@link ModerationConfigResolver} 按 boId、数字人 code
 * 解析为 {@link ModerationRuntimeFlags}（severe / default）；编排顺序为本地 AI 规则 → 远程文本/图审。
 * 远程调用还依赖 {@code chatbot.sensitive.enabled=1}。
 * </p>
 *
 * @author system
 * @date 2025-01-XX
 */
@Slf4j
@Service
public class SensitiveWordServiceImpl implements SensitiveWordService {

    @Value("${chatbot.sensitive.enabled:false}")
    private String sensitiveEnabled;

    /** Apollo JSON：severe 名单 + default 开关，见 {@link ConstantsSystem} moderation 分区注释示例 */
    @Value("${moderation.config.v2:}")
    private String moderationConfigJson;

    @Resource
    private SensitiveWordCheckResultDao sensitiveWordCheckResultDao;

    @Resource
    private AsyncSensitiveWordPersistService asyncSensitiveWordPersistService;

    /**
     * 有敏感词时的回复（问题/回复侧统一文案）
     */
    private static final String SENSITIVE_WORD_REPLY = "您的问题不符合平台规范，请您换个问题。";

    /** 文本审核日志：问题侧 */
    private static final String MODERATION_LOG_SCENE_QUESTION = "问题";
    /** 文本审核日志：回复侧 */
    private static final String MODERATION_LOG_SCENE_ANSWER = "回复";

    @Override
    public boolean containsSensitiveWord(WebhookVo webhookVo, String humanCode) {
        boolean isContainSensitiveWord = false;
        try {
            if (null == webhookVo.getMessages()) {
                return false;
            }
            JSONObject configRoot = parseModerationConfigOrNull();
            // 1. 按 boId + 数字人 code 解析 severe/default 开关
            ModerationRuntimeFlags flags = ModerationConfigResolver.resolveFlags(
                webhookVo.getBoId(), ModerationConfigResolver.resolveAgentCode(humanCode, webhookVo), configRoot);
            if (configRoot == null || !hasQuestionModerationInputForWebhook(webhookVo, flags)) {
                return false;
            }
            logModerationProfile(webhookVo.getBoId(), flags);
            QuestionModerationOutcome outcome = runQuestionModeration(
                webhookVo.getMessages(), parseMsgInputOrNull(webhookVo.getMsgInput()), flags);
            isContainSensitiveWord = outcome.mergedResult().getBooleanValue("result");
            List<SensitiveWordCheckResult> records = buildQuestionCheckRecords(outcome);
            for (SensitiveWordCheckResult record : records) {
                fillQuestionCheckContext(record, webhookVo, humanCode);
            }
            persistQuestionCheckRecords(records);
        } catch (RuntimeException e) {
            log.error("敏感词检查服务异常,webhookVo:{}", webhookVo, e);
        }
        return isContainSensitiveWord;
    }

    @Override
    public boolean containsSensitiveWord(ChatMessageConversation conversation, String humanCode) {
        boolean isContainSensitiveWord = false;
        try {
            if (conversation == null || StringUtils.isBlank(conversation.getTitle())) {
                return false;
            }
            JSONObject configRoot = parseModerationConfigOrNull();
            if (configRoot == null) {
                return false;
            }
            String boId = ModerationConfigResolver.resolveBoIdFromConversation(conversation);
            // 会话场景：params.userId + 入参 humanCode 参与名单判断
            ModerationRuntimeFlags flags = ModerationConfigResolver.resolveFlags(boId, humanCode, configRoot);
            Messages messages = new Messages();
            messages.setTitle(conversation.getTitle());
            logModerationProfile(boId, flags);
            QuestionModerationOutcome outcome = runQuestionModeration(messages, null, flags);
            isContainSensitiveWord = outcome.mergedResult().getBooleanValue("result");
            List<SensitiveWordCheckResult> records = buildQuestionCheckRecords(outcome);
            if (records.isEmpty()) {
                JSONArray contents = extractMatchedContents(outcome.mergedResult(), isContainSensitiveWord);
                records = List.of(buildCheckResultRecord(
                    isContainSensitiveWord, truncateForStore(conversation.getTitle()), contents,
                    ConstantsSystem.SENSITIVE_CONTENT_CHECK_TYPE_QUESTION, outcome.mergedResult()));
            }
            for (SensitiveWordCheckResult record : records) {
                fillConversationCheckContext(record, conversation, humanCode);
            }
            persistQuestionCheckRecords(records);
        } catch (RuntimeException e) {
            log.error("敏感词检查服务异常,conversation:{}", conversation, e);
        }
        return isContainSensitiveWord;
    }

    @Override
    public void handleSensitiveWord(WebhookVo webhookVo) {
        webhookVo.getMessages().setTitle(SENSITIVE_WORD_REPLY);
        webhookVo.setHasSensitive(true);
    }

    @Override
    public void handleSensitiveWord(ChatMessageConversation conversation) {
        conversation.setTitle(SENSITIVE_WORD_REPLY);
    }

    /**
     * 执行问题侧审核：文字与图片分别出结果；落库时各写一条记录。
     *
     * @param flags    已由 {@link ModerationConfigResolver} 合成的开关
     * @param msgInput Webhook 场景传解析后的 msgInput；仅 Messages 时传 null
     */
    private QuestionModerationOutcome runQuestionModeration(Messages messages, JSONObject msgInput,
                                                            ModerationRuntimeFlags flags) {
        String title = messages == null ? null : messages.getTitle();
        boolean hasTitle = StringUtils.isNotBlank(title);
        boolean questionTextEnabled = flags.localRuleEnabled() || flags.questionTextRemoteEnabled();
        boolean textChecked = hasTitle && questionTextEnabled;
        // 1. 问题文本：本地规则 → 远程文本
        JSONObject textResult = textChecked
            ? checkContent(title, flags.localRuleEnabled(), flags.questionTextRemoteEnabled(),
                MODERATION_LOG_SCENE_QUESTION)
            : passResult();
        // 2. 问题图片：开关开且解析到 http(s) URL 时才图审
        String imagePath = flags.questionImageRemoteEnabled()
            ? resolveImagePathForQuestion(messages, msgInput) : null;
        boolean imageChecked = StringUtils.isNotBlank(imagePath);
        if (flags.questionImageRemoteEnabled()) {
            if (messages != null && isImageFileType(messages.getFileType()) && !imageChecked) {
                log.warn("fileType=image 但未提供可审核的图片 URL（fileUrl 或 http(s) payload）");
            }
            if (msgInput != null && isImageFileType(msgInput.getString("fileType")) && !imageChecked) {
                log.warn("msgInput.fileType=image 但未提供可审核的图片 URL（fileUrl 或 http(s) payload）");
            }
        }
        JSONObject imageResult = imageChecked
            ? checkImageContent(imagePath, flags.imageCensorStrategyId()) : passResult();
        return new QuestionModerationOutcome(
            mergeModerationResults(textResult, imageResult),
            textResult,
            imageResult,
            textChecked,
            imageChecked,
            truncateForStore(StringUtils.defaultString(title)),
            truncateForStore(StringUtils.defaultString(imagePath))
        );
    }

    /** 文字/图片各生成一条审核记录（仅包含实际执行过的审核项）。 */
    private List<SensitiveWordCheckResult> buildQuestionCheckRecords(QuestionModerationOutcome outcome) {
        List<SensitiveWordCheckResult> records = new ArrayList<>(2);
        if (outcome.textChecked()) {
            boolean textHit = outcome.textResult().getBooleanValue("result");
            records.add(buildCheckResultRecord(
                textHit,
                outcome.textContentForStore(),
                extractMatchedContents(outcome.textResult(), textHit),
                ConstantsSystem.SENSITIVE_CONTENT_CHECK_TYPE_QUESTION,
                outcome.textResult()));
        }
        if (outcome.imageChecked()) {
            boolean imageHit = outcome.imageResult().getBooleanValue("result");
            records.add(buildCheckResultRecord(
                imageHit,
                outcome.imageContentForStore(),
                extractMatchedContents(outcome.imageResult(), imageHit),
                ConstantsSystem.SENSITIVE_CONTENT_CHECK_TYPE_IMAGE,
                outcome.imageResult()));
        }
        return records;
    }

    private void persistQuestionCheckRecords(List<SensitiveWordCheckResult> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        asyncSensitiveWordPersistService.asyncBatchInsertCheckResults(new ArrayList<>(records));
    }

    /**
     * 图片路径：Webhook 优先 msgInput；否则取 messages.fileUrl/payload。
     */
    private static String resolveImagePathForQuestion(Messages messages, JSONObject msgInput) {
        if (msgInput != null && isImageFileType(msgInput.getString("fileType"))) {
            return resolveImagePathFromMsgInput(msgInput);
        }
        if (messages != null && isImageFileType(messages.getFileType())) {
            return resolveImagePathForCensor(messages);
        }
        return null;
    }

    /** 回复侧审核，开关来自已解析的 flags。 */
    private JSONObject checkAnswerContent(String content, ModerationRuntimeFlags flags) {
        return checkContent(content, flags.localRuleEnabled(), flags.answerTextRemoteEnabled(),
            MODERATION_LOG_SCENE_ANSWER);
    }

    private JSONObject checkImageContent(String imagePath, Integer strategyId) {
        if (StringUtils.isBlank(imagePath)) {
            return passResult();
        }
        return doImageCensor(imagePath, resolveImageCensorStrategyId(strategyId));
    }

    @Override
    public String filterAnswerBeforePublish(String rawAnswer, WebhookVo webhookVo, String humanCode) {
        log.info("filterAnswerBeforePublish rawAnswer={} webhookVo={} humanCode={}",
            rawAnswer, webhookVo, humanCode);
        if (StringUtils.isBlank(rawAnswer)) {
            return rawAnswer;
        }
        if (SENSITIVE_WORD_REPLY.equals(rawAnswer)) {
            return rawAnswer;
        }
        try {
            JSONObject configRoot = parseModerationConfigOrNull();
            if (configRoot == null) {
                return rawAnswer;
            }
            // 发布前按当前用户/数字人解析档位后审回复
            ModerationRuntimeFlags flags = ModerationConfigResolver.resolveFlags(
                webhookVo != null ? webhookVo.getBoId() : null,
                ModerationConfigResolver.resolveAgentCode(humanCode, webhookVo),
                configRoot);
            logModerationProfile(webhookVo != null ? webhookVo.getBoId() : null, flags);
            JSONObject resultObj = checkAnswerContent(rawAnswer, flags);
            boolean isContainSensitiveWord = resultObj.getBooleanValue("result");
            JSONArray contents = extractMatchedContents(resultObj, isContainSensitiveWord);
            String storedContent = truncateForStore(rawAnswer);
            SensitiveWordCheckResult record = buildCheckResultRecord(
                isContainSensitiveWord, storedContent, contents,
                ConstantsSystem.SENSITIVE_CONTENT_CHECK_TYPE_ANSWER, resultObj);
            fillQuestionCheckContext(record, webhookVo, humanCode);
            asyncSensitiveWordPersistService.asyncBatchInsertCheckResults(List.of(record));
            if (isContainSensitiveWord) {
                if (webhookVo != null) {
                    webhookVo.setHasSensitive(true);
                }
                log.warn("回复审核拦截 questionId={} contentLen={}",
                    webhookVo != null ? webhookVo.getQuestionId() : "", rawAnswer.length());
                return SENSITIVE_WORD_REPLY;
            }
        } catch (RuntimeException e) {
            log.error("回复审核落库异常,questionId:{}", webhookVo != null ? webhookVo.getQuestionId() : "", e);
        }
        return rawAnswer;
    }

    /**
     * 本地 AI 规则优先，再远程敏感词。
     *
     * @param moderationScene 日志场景：{@link #MODERATION_LOG_SCENE_QUESTION} / {@link #MODERATION_LOG_SCENE_ANSWER}
     */
    private JSONObject checkContent(String content, boolean ruleEnabled, boolean remoteEnabled, String moderationScene) {
        JSONObject pass = passResult();
        if (StringUtils.isBlank(content)) {
            return pass;
        }
        // 1. 本地 AI 规则
        if (ruleEnabled) {
            ModerationResult moderationResult = UserContentModerationUtil.moderateUserContent(content, true);
            if (moderationResult.isNeedFilter()) {
                log.warn("[{}]规则审核拦截 contentLen={} riskLevel={} riskScore={} categories={}",
                    moderationScene, content.length(), moderationResult.getRiskLevel(), moderationResult.getRiskScore(),
                    moderationResult.getFilterCategories());
                return buildRuleHitResult(moderationResult);
            }
        }
        // 2. 远程敏感词
        if (remoteEnabled) {
            JSONObject remoteResult = doRemoteTextCensor(content);
            if (remoteResult.getBooleanValue("result")) {
                log.warn("[{}]远程敏感词拦截 contentLen={}", moderationScene, content.length());
            }
            return remoteResult;
        }
        return pass;
    }

    private static JSONObject passResult() {
        JSONObject pass = new JSONObject();
        pass.put("result", false);
        return pass;
    }

    /** 读取并解析 {@code moderation.config}；空或 JSON 非法时返回 null（视为未配置审核）。 */
    private JSONObject parseModerationConfigOrNull() {
        if (StringUtils.isBlank(moderationConfigJson)) {
            return null;
        }
        try {
            return JSONObject.parseObject(moderationConfigJson);
        } catch (RuntimeException e) {
            log.warn("解析 {} 失败: {}", ConstantsSystem.MODERATION_CONFIG_APOLLO_KEY, e.getMessage());
            return null;
        }
    }

    /** 联调时输出当前请求命中的 severe/default 与各开关（仅 debug）。 */
    private void logModerationProfile(String boId, ModerationRuntimeFlags flags) {
        if (!log.isDebugEnabled()) {
            return;
        }
        log.debug("moderation profile boId={} severe={} localRule={} qTextRemote={} qImageRemote={} aTextRemote={}",
            boId, flags.severeProfile(), flags.localRuleEnabled(), flags.questionTextRemoteEnabled(),
            flags.questionImageRemoteEnabled(), flags.answerTextRemoteEnabled());
    }

    /** 入参优先；未传时从 moderation.config 读取 imageCensorStrategyId。 */
    private Integer resolveImageCensorStrategyId(Integer strategyId) {
        if (strategyId != null) {
            return strategyId;
        }
        JSONObject configRoot = parseModerationConfigOrNull();
        return configRoot == null ? null
            : configRoot.getInteger(ConstantsSystem.MODERATION_CFG_IMAGE_CENSOR_STRATEGY_ID);
    }

    private JSONObject buildRuleHitResult(ModerationResult moderationResult) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("result", true);
        JSONObject data = new JSONObject();
        JSONArray contents = new JSONArray();
        JSONObject detail = new JSONObject();
        detail.put("source", ConstantsSystem.SENSITIVE_MATCHED_SOURCE_RULE);
        detail.put("categories", moderationResult.getFilterCategories());
        detail.put("reason", moderationResult.getFilterReason());
        detail.put("keywords", moderationResult.getMatchedKeywords());
        detail.put("riskScore", moderationResult.getRiskScore());
        detail.put("riskLevel", moderationResult.getRiskLevel());
        contents.add(detail);
        data.put("contents", contents);
        resultObj.put("data", data);
        return resultObj;
    }

    private JSONObject doRemoteTextCensor(String content) {
        return parseRemoteCensorResponse(
            ContentUtils.reqContentCensor(content), ConstantsSystem.SENSITIVE_MATCHED_SOURCE_REMOTE);
    }

    private JSONObject doImageCensor(String imagePath, Integer strategyId) {
        return parseRemoteCensorResponse(
            ContentUtils.reqImageCensor(imagePath, strategyId), ConstantsSystem.SENSITIVE_MATCHED_SOURCE_IMAGE);
    }

    /**
     * 解析 basicservice 文本/图像审核统一响应：result=0 且 data.isContainSensitiveWord=1 视为命中。
     */
    private JSONObject parseRemoteCensorResponse(JSONObject jsonObject, String matchedSource) {
        JSONObject resultObj = passResult();
        if (!"1".equals(sensitiveEnabled)) {
            return resultObj;
        }
        if (jsonObject == null) {
            return resultObj;
        }
        if (!"0".equals(jsonObject.getString("result"))) {
            return resultObj;
        }
        JSONObject data = jsonObject.getJSONObject("data");
        if (data == null) {
            return resultObj;
        }
        if ("0".equals(data.getString("isContainSensitiveWord"))) {
            return resultObj;
        }
        resultObj.put("result", true);
        tagRemoteMatchedContents(data.getJSONArray("contents"), matchedSource);
        resultObj.put("data", data);
        return resultObj;
    }

    private static void tagRemoteMatchedContents(JSONArray contents, String source) {
        if (contents == null || contents.isEmpty()) {
            return;
        }
        for (int i = 0; i < contents.size(); i++) {
            Object item = contents.get(i);
            if (item instanceof JSONObject jsonObject && !jsonObject.containsKey("source")) {
                jsonObject.put("source", source);
            }
        }
    }

    private static String truncateForStore(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 2000 ? text.substring(0, 2000) : text;
    }

    private static void fillQuestionCheckContext(SensitiveWordCheckResult record, WebhookVo webhookVo,
                                                 String humanCode) {
        if (webhookVo == null) {
            return;
        }
        record.setQuestionId(webhookVo.getQuestionId());
        record.setConversationId(webhookVo.getConversationId());
        String boId = webhookVo.getBoId();
        if (StringUtils.isNumeric(boId)) {
            record.setUserId(Long.parseLong(boId));
        }
        if (StringUtils.isNumeric(webhookVo.getEnterpriseId())) {
            record.setEnterpriseId(Long.parseLong(webhookVo.getEnterpriseId()));
        }
        if (StringUtils.isNotBlank(humanCode)) {
            record.setDigitalHumanCode(humanCode);
        } else if (StringUtils.isNotBlank(webhookVo.getCode())) {
            record.setDigitalHumanCode(webhookVo.getCode());
        } else if (StringUtils.isNotBlank(webhookVo.getHumanCode())) {
            record.setDigitalHumanCode(webhookVo.getHumanCode());
        }
        String reqUrl = webhookVo.getReqUrl();
        if (StringUtils.isNotBlank(reqUrl)) {
            record.setReqUrl(reqUrl.length() > 255 ? reqUrl.substring(0, 255) : reqUrl);
        }
        record.setIpAddress(webhookVo.getIpAddress());
    }

    private static void fillConversationCheckContext(SensitiveWordCheckResult record,
                                                     ChatMessageConversation conversation, String humanCode) {
        if (conversation == null) {
            return;
        }
        record.setQuestionId("");
        record.setConversationId(conversation.getConversationId());
        if (conversation.getUserId() != null) {
            record.setUserId(conversation.getUserId());
        } else if (conversation.getParams() != null && conversation.getParams().get("userId") != null) {
            record.setUserId(Long.parseLong(conversation.getParams().get("userId").toString()));
        }
        if (StringUtils.isNumeric(conversation.getEnterpriseId())) {
            record.setEnterpriseId(Long.parseLong(conversation.getEnterpriseId()));
        }
        record.setDigitalHumanCode(humanCode);
        String reqUrl = conversation.getReqUrl();
        if (StringUtils.isNotBlank(reqUrl)) {
            record.setReqUrl(reqUrl.length() > 255 ? reqUrl.substring(0, 255) : reqUrl);
        }
        record.setIpAddress(conversation.getIpAddress());
    }

    private static SensitiveWordCheckResult buildCheckResultRecord(boolean isContainSensitiveWord, String title,
                                                                   JSONArray contents, int contentCheckType,
                                                                   JSONObject resultObj) {
        int checkResult = isContainSensitiveWord ? 3 : 1;
        SensitiveWordCheckResult record = new SensitiveWordCheckResult();
        record.setCheckResult(checkResult);
        record.setContentCheckType(contentCheckType);
        record.setHitSource(resolveHitSource(resultObj, isContainSensitiveWord));
        record.setQuestionContent(title);
        record.setMatchedWords(contents.toString());
        record.setMatchedCount(contents.size());
        return record;
    }

    /**
     * 根据审核结果 JSON 解析命中来源（与 matched_words 中 source 字段对齐）。
     */
    private static int resolveHitSource(JSONObject resultObj, boolean isContainSensitiveWord) {
        if (!isContainSensitiveWord) {
            return ConstantsSystem.SENSITIVE_HIT_SOURCE_NONE;
        }
        JSONArray contents = extractMatchedContents(resultObj, true);
        if (!contents.isEmpty()) {
            Object first = contents.getFirst();
            if (first instanceof JSONObject detail) {
                String source = detail.getString("source");
                if (ConstantsSystem.SENSITIVE_MATCHED_SOURCE_RULE.equals(source)) {
                    return ConstantsSystem.SENSITIVE_HIT_SOURCE_LOCAL;
                }
                if (ConstantsSystem.SENSITIVE_MATCHED_SOURCE_IMAGE.equals(source)) {
                    return ConstantsSystem.SENSITIVE_HIT_SOURCE_IMAGE;
                }
            }
        }
        return ConstantsSystem.SENSITIVE_HIT_SOURCE_REMOTE;
    }

    private static JSONArray extractMatchedContents(JSONObject resultObj, boolean isContainSensitiveWord) {
        if (!isContainSensitiveWord) {
            return new JSONArray();
        }
        JSONObject data = resultObj.getJSONObject("data");
        if (data == null) {
            return new JSONArray();
        }
        JSONArray contents = data.getJSONArray("contents");
        return contents != null ? contents : new JSONArray();
    }

    private static boolean isImageFileType(String fileType) {
        return "image".equalsIgnoreCase(StringUtils.trimToEmpty(fileType));
    }

    /**
     * Webhook 是否应进入问题侧审核：至少有一项问题侧能力开启，且存在 title 或（图审开 + 可审图片 URL）。
     */
    private static boolean hasQuestionModerationInputForWebhook(WebhookVo webhookVo, ModerationRuntimeFlags flags) {
        if (webhookVo == null || webhookVo.getMessages() == null || flags == null) {
            return false;
        }
        // 各开关全关则直接跳过，避免无意义落库
        if (!flags.hasAnyQuestionModerationEnabled()) {
            return false;
        }
        if (StringUtils.isNotBlank(webhookVo.getMessages().getTitle())) {
            return true;
        }
        if (!flags.questionImageRemoteEnabled()) {
            return false;
        }
        return hasImageInMsgInput(webhookVo.getMsgInput());
    }

    private static boolean hasImageInMsgInput(String msgInputStr) {
        JSONObject msgInput = parseMsgInputOrNull(msgInputStr);
        return msgInput != null
            && isImageFileType(msgInput.getString("fileType"))
            && StringUtils.isNotBlank(resolveImagePathFromMsgInput(msgInput));
    }

    private static JSONObject parseMsgInputOrNull(String msgInputStr) {
        if (StringUtils.isBlank(msgInputStr)) {
            return null;
        }
        try {
            return JSONObject.parseObject(msgInputStr);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** msgInput 图片审核 URL：优先 fileUrl，其次 payload 中的 http(s) 直链。 */
    private static String resolveImagePathFromMsgInput(JSONObject msgInput) {
        if (msgInput == null) {
            return null;
        }
        String fileUrl = StringUtils.trimToNull(msgInput.getString("fileUrl"));
        if (isHttpOrHttpsUrl(fileUrl)) {
            return fileUrl;
        }
        String payload = StringUtils.trimToNull(msgInput.getString("payload"));
        if (isHttpOrHttpsUrl(payload)) {
            return payload;
        }
        return null;
    }

    /**
     * 图像审核接口要求完整 http(s) URL：优先 messages.fileUrl，其次 messages.payload 中的直链。
     */
    private static String resolveImagePathForCensor(Messages messages) {
        if (messages == null) {
            return null;
        }
        String fileUrl = StringUtils.trimToNull(messages.getFileUrl());
        if (isHttpOrHttpsUrl(fileUrl)) {
            return fileUrl;
        }
        String payload = StringUtils.trimToNull(messages.getPayload());
        if (isHttpOrHttpsUrl(payload)) {
            return payload;
        }
        return null;
    }

    private static boolean isHttpOrHttpsUrl(String url) {
        if (StringUtils.isBlank(url)) {
            return false;
        }
        String trimmed = url.trim().toLowerCase();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    /** 文本与图片任一命中则合并为命中结果。 */
    private static JSONObject mergeModerationResults(JSONObject textResult, JSONObject imageResult) {
        boolean textHit = textResult != null && textResult.getBooleanValue("result");
        boolean imageHit = imageResult != null && imageResult.getBooleanValue("result");
        if (!textHit && !imageHit) {
            return textResult != null ? textResult : passResult();
        }
        if (textHit && !imageHit) {
            return textResult;
        }
        if (!textHit) {
            return imageResult;
        }
        JSONObject merged = new JSONObject();
        merged.put("result", true);
        JSONObject data = new JSONObject();
        JSONArray contents = new JSONArray();
        contents.addAll(extractMatchedContents(textResult, true));
        contents.addAll(extractMatchedContents(imageResult, true));
        data.put("contents", contents);
        merged.put("data", data);
        return merged;
    }

    @Override
    public List<SensitiveWordStatisticVo> getStatisticByDay(SensitiveWordStatisticParam param) {
        List<SensitiveWordStatisticVo> dbResultList = sensitiveWordCheckResultDao.selectStatisticByDay(param);
        if (param.getStartDay() == null || param.getEndDay() == null) {
            return dbResultList;
        }
        Map<String, SensitiveWordStatisticVo> resultMap = new HashMap<>();
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        for (SensitiveWordStatisticVo vo : dbResultList) {
            if (vo.getDate() != null) {
                String dateKey = sdf.format(vo.getDate());
                resultMap.put(dateKey, vo);
            }
        }
        List<String> allDays = DateTimeUtils.listAllDays(param.getStartDay(), param.getEndDay());
        List<SensitiveWordStatisticVo> resultList = new ArrayList<>();
        for (String dayStr : allDays) {
            SensitiveWordStatisticVo vo = resultMap.get(dayStr);
            if (vo == null) {
                vo = new SensitiveWordStatisticVo();
                try {
                    vo.setDate(sdf.parse(dayStr));
                } catch (ParseException e) {
                    log.error("日期解析失败: {}", dayStr, e);
                    continue;
                }
                vo.setPassCount(0);
                vo.setSuspectCount(0);
                vo.setRejectCount(0);
            }
            resultList.add(vo);
        }
        return resultList;
    }

    @Override
    public SensitiveWordTotalStatisticVo getTotalStatistic() {
        return sensitiveWordCheckResultDao.selectTotalStatistic();
    }

    @Override
    public List<String> getDistinctReqUrlList() {
        return sensitiveWordCheckResultDao.selectDistinctReqUrl();
    }

}
