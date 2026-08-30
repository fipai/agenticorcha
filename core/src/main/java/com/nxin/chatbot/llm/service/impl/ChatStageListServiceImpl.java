package com.nxin.chatbot.llm.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageReplyTimingDao;
import com.nxin.chatbot.conversation.domain.ChatMessageReplyTiming;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.conversation.dto.ChatMessageTokenDto;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.StageHistoryParam;
import com.nxin.chatbot.digital.domain.StageHistoryResultVo;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.vo.StatisticDayDetailVo;
import com.nxin.chatbot.label.dao.UserFeedbackDao;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.llm.dao.ChatStageDetailDao;
import com.nxin.chatbot.llm.dao.ChatStageListDao;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
import com.nxin.chatbot.llm.domain.ChatStageList;
import com.nxin.chatbot.llm.service.ChatStageListService;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @Description: TODO
 * @Author: wenyongyuan
 * @Date: 2024/3/20
 **/
@Service
@Slf4j
public class ChatStageListServiceImpl implements ChatStageListService {


    @Resource
    private ChatStageListDao chatStageListDao;
    @Resource
    private ChatStageDetailDao stageDetailDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private UserFeedbackDao userFeedbackDao;
    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;
    @Resource
    private ChatMessageReplyTimingDao chatMessageReplyTimingDao;

    @Override
    public SysResult<?> queryPageList(StageHistoryParam stageHistoryParam) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        int total = chatStageListDao.queryTotal(stageHistoryParam);
        if (total == 0) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", total);
        List<ChatStageList> chatStageLists = chatStageListDao.queryPageList(stageHistoryParam);
        Map<String, List<UserFeedback>> feedbackMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(chatStageLists)){
            Map<String, ChatStageDetail> replyMap = new HashMap<>();
            List<String> questionIdList = chatStageLists.stream().map(ChatStageList::getQuestionId).toList();
            if (!questionIdList.isEmpty()){
               replyMap = stageDetailDao.queryReplyListByQuestionIdLIst(questionIdList);
                List<UserFeedback> feedbackByQuestionList = userFeedbackDao.findFeedbackByQuestionList(questionIdList);
                if (!CollectionUtils.isEmpty(feedbackByQuestionList)){
                    feedbackMap = feedbackByQuestionList.stream().collect(Collectors.groupingBy(UserFeedback::getQuestionId));
                }
            }
            // 注意 这里不能用轮次去查询 因为一个list不一定包含整个轮次
            Map<Long, ChatMessageTokenDto> tokenNumMap = new HashMap<>();
            List<Long> idList = chatStageLists.stream().map(ChatStageList::getId).toList();
            if (!idList.isEmpty()){
                 tokenNumMap = stageDetailDao.queryTokenNumByListIdList(idList);
            }
            Map<String, ChatMessageReplyTiming> timingMap = new HashMap<>();
            if (!questionIdList.isEmpty()) {
                List<ChatMessageReplyTiming> timingList = chatMessageReplyTimingDao.selectByQuestionIdList(questionIdList);
                if (!CollectionUtils.isEmpty(timingList)) {
                    timingMap = timingList.stream()
                            .collect(Collectors.toMap(ChatMessageReplyTiming::getQuestionId, t -> t, (a, b) -> a));
                }
            }
            Map<String, ChatStageDetail> finalReplyMap = replyMap;
            Map<Long, ChatMessageTokenDto> finalTokenNumMap = tokenNumMap;
            Map<String, List<UserFeedback>> finalFeedbackMap = feedbackMap;
            Map<String, ChatMessageReplyTiming> finalTimingMap = timingMap;
            chatStageLists.forEach(item ->{
                String questionId = item.getQuestionId();
                ChatStageDetail chatStageDetail = finalReplyMap.get(questionId);
                if (chatStageDetail != null){
                    item.setReplyContent(chatStageDetail.getContent());
                }
                item.setFeedbackList(finalFeedbackMap.get(questionId));
                Long id = item.getId();
                ChatMessageTokenDto chatMessageTokenDto = finalTokenNumMap.get(id);
                if (chatMessageTokenDto != null){
                    item.setTokenNum(chatMessageTokenDto.getTokenNum());
                }
                ChatMessageReplyTiming timing = finalTimingMap.get(questionId);
                if (timing != null) {
                    item.setReplyTimingEntryPoint(timing.getEntryPoint());
                    item.setFirstWaitMs(timing.getFirstWaitMs());
                    item.setReplyTotalMs(timing.getTotalMs());
                }
            });
        }
        resultObj.put("list", chatStageLists);
        return SysResult.success(resultObj);
    }
    @Override
    public List<ChatStageList> queryDetailList(StageHistoryParam stageHistoryParam) {
        stageHistoryParam.setPageNum(1);
        stageHistoryParam.setPageSize(10000);
        List<ChatStageList> resultList = new ArrayList<>();
        List<ChatStageList> chatStageLists = chatStageListDao.queryPageList(stageHistoryParam);
        if (!CollectionUtils.isEmpty(chatStageLists)) {
            Map<String, StatisticDayDetailVo> questionTokenMap  = new HashMap<>();
            // 查询列表id
            List<Long> listIdList = chatStageLists.stream().map(ChatStageList::getId).toList();
            // 根据listId查询问题和回复集合
            List<ChatStageDetail> chatStageDetails = stageDetailDao.queryQuestionAndReply(listIdList);
            // 根据问题id查询token num 消耗数
            if (!CollectionUtils.isEmpty(chatStageDetails)) {
                List<String> questionIdList = chatStageDetails.stream().map(ChatStageDetail::getQuestionId).distinct().collect(Collectors.toList());
                questionTokenMap = chatMessageTokenDao.selectTokenNumByQuestionIdList(questionIdList);
            }
            // 根据listId分组
            Map<Long, List<ChatStageDetail>> map = chatStageDetails.stream().collect(Collectors.groupingBy(ChatStageDetail::getListId));
            for (ChatStageList chatStageList : chatStageLists) {
                Long listId = chatStageList.getId();
                List<ChatStageDetail> chatStageDetails1 = map.get(listId);
                if (CollectionUtils.isEmpty(chatStageDetails1)) {
                    continue;
                }
                // 问题集合
                List<ChatStageDetail> questionList = chatStageDetails1.stream()
                        .filter(item -> 1 == item.getContentType())
                        .toList();
                // 回答集合
                Map<String, ChatStageDetail> replyMap = chatStageDetails1.stream()
                        .filter(item -> 3 == item.getContentType())
                        .collect(Collectors.toMap(ChatStageDetail::getQuestionId, item -> item, (k1, k2) -> k1));
                for (ChatStageDetail chatStageDetail : questionList) {
                    ChatStageList chatStageList1 = new ChatStageList();
                    BeanUtils.copyProperties(chatStageList, chatStageList1);
                    String content = chatStageDetail.getContent();
                    chatStageList1.setTitle(parseTitle(content));
                    ChatStageDetail chatStageDetail1 = replyMap.get(chatStageDetail.getQuestionId());
                    if (null == chatStageDetail1) {
                        log.warn("问题：【{}】的回复为空", chatStageDetail.getQuestionId());
                    } else {
                        String content1 = chatStageDetail1.getContent();
                        if (StringUtils.isNotBlank(content1)){
                            chatStageList1.setReplyContent(content1.replaceAll("[\n\r\t ]", ""));
                        }
                    }
                    StatisticDayDetailVo statisticDayDetailVo = questionTokenMap.get(chatStageDetail.getQuestionId());
                    if (null != statisticDayDetailVo) {
                        chatStageList1.setTokenNum((int) Math.min(statisticDayDetailVo.getTokenCount(), Integer.MAX_VALUE));
                    }
                    resultList.add(chatStageList1);
                }
            }
        }
        return resultList;
    }

    @Override
    public SysResult<?> queryDetail(Long listId) {
        ChatStageList chatStageList = chatStageListDao.selectByPrimaryKey(listId);
        if (null == chatStageList) {
            return SysResult.fail("没找到的该日志");
        }
        String humanCode = chatStageList.getHumanCode();
        DigitalHuman digitalHuman = digitalHumanDao.selectByCode(humanCode);
        JSONObject resultObj = new JSONObject();
        resultObj.put("digitalHuman", digitalHuman);
        resultObj.put("detailList", new ArrayList<>());
        List<ChatStageDetail> detailList = stageDetailDao.queryListByListId(listId);
        if (CollectionUtils.isEmpty(detailList)) {
            return SysResult.success(resultObj);
        }
        // 获取url
        fillUrl(detailList);
        ArrayList<StageHistoryResultVo> resultList = new ArrayList<>();
        // 根据问题id分组
        Map<String, List<ChatStageDetail>> stageDetailMap = detailList.stream()
                .collect(Collectors.groupingBy(ChatStageDetail::getQuestionId, LinkedHashMap::new, Collectors.toList()));
        // 问题id
        Map<String, List<ChatMessageToken>> questionTokenMap = new HashMap<>();
        Map<String, List<UserFeedback>> feedBackMap = new HashMap<>();
        List<String> questionIdList = stageDetailMap.keySet().stream().toList();
        if (!CollectionUtils.isEmpty(questionIdList)) {
            List<ChatMessageToken> chatMessageTokens = chatMessageTokenDao.selectDetailByQuestionIdList(questionIdList);
            if (!CollectionUtils.isEmpty(chatMessageTokens)) {
                questionTokenMap = chatMessageTokens.stream().collect(Collectors.groupingBy(ChatMessageToken::getQuestionId));
            }
            // 反馈
            List<UserFeedback> feedbackByQuestionList = userFeedbackDao.findFeedbackByQuestionList(questionIdList);
            if (!CollectionUtils.isEmpty(feedbackByQuestionList)){
                feedBackMap = feedbackByQuestionList.stream().collect(Collectors.groupingBy(UserFeedback::getQuestionId));
            }
        }
        for (Map.Entry<String, List<ChatStageDetail>> stage : stageDetailMap.entrySet()) {
            List<ChatStageDetail> value = stage.getValue();
            Optional<ChatStageDetail> first = value.stream().filter(d -> d.getContentType() != null && d.getContentType() == 1).findFirst();
            if (first.isPresent()){
                // 问题
                StageHistoryResultVo resultVo = new StageHistoryResultVo();
                ChatStageDetail chatStageDetail = first.get();
                resultVo.setQuestion(chatStageDetail);
                String questionId = chatStageDetail.getQuestionId();
                List<ChatMessageToken> chatMessageTokens = questionTokenMap.get(questionId);
                resultVo.setTokenList(chatMessageTokens);
                resultVo.setFeedbackList(feedBackMap.get(questionId));
                // 答案
                value.stream().filter(d -> d.getContentType()!= null && d.getContentType() == 3).findFirst().ifPresent(resultVo::setReply);
                // 思考过程
                value.stream().filter(d -> d.getContentType()!= null && d.getContentType() == 2).forEach(chatStageDetail1 -> {
                    List<ChatStageDetail> captionList = resultVo.getCaptionList();
                    if (null  == captionList){
                        captionList = new ArrayList<>();
                    }
                    captionList.add(chatStageDetail1);
                    resultVo.setCaptionList(captionList);
                });
                resultList.add(resultVo);
            }
        }
        resultObj.put("detailList", resultList);
        return SysResult.success(resultObj);
    }

    /**
     * 填充数字人信息
     * @param detailList
     */
    private void fillUrl(List<ChatStageDetail> detailList) {
        List<ChatStageDetail> list = detailList.stream().filter(chatStageDetail -> Constants.CONTENT_TYPE_OF_QUESTION != chatStageDetail.getContentType()).toList();
        Set<String> humanCodeSet = list.stream().map(ChatStageDetail::getHumanCode).collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(humanCodeSet)){
            return;
        }
        HashMap<String, DigitalHuman> humanMap = new HashMap<>();
        for (String s : humanCodeSet) {
            if (StringUtils.isBlank(s)){
                continue;
            }
            DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(s);
            if (null  == human){
                continue;
            }
            humanMap.put(s, human);
        }
        for (ChatStageDetail chatStageDetail : detailList) {
            String humanCode = chatStageDetail.getHumanCode();
            if (StringUtils.isBlank(humanCode)){
                continue;
            }
            DigitalHuman digitalHuman = humanMap.get(humanCode);
            if (digitalHuman != null){
                chatStageDetail.setPortraitUrl(digitalHuman.getPortraitUrl());
            }
        }
    }

    @Override
    public void deleteOutOfDateData() {
        // 获取100前的凌晨
        Date minusDaysZero = DateTimeUtils.getMinusDaysZero(100);
        log.info("deleteOutOfDateData() 得到的时间是：[{}]", minusDaysZero);
        try {
            while (true) {
                // 这里每次拿100条
                List<Long> idListByTime = chatStageListDao.selectIdListByTimeWithLimit(minusDaysZero);
                log.info("deleteOutOfDateData() time:[{}], listSize:[{}]", minusDaysZero, idListByTime.size());
                if (CollectionUtils.isEmpty(idListByTime)) {
                    log.warn("deleteOutOfDateData() 没有需要删除的数据了");
                    return;
                }
                for (Long listId : idListByTime) {
                    int num = stageDetailDao.deleteByListId(listId);
                    log.info("通过listId:[{}]删除：[{}]条数据", listId, num);
                    chatStageListDao.deleteByPrimaryKey(listId);
                }
                log.info("睡眠1s");
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            log.error("deleteOutOfDateData() 异常", e);
        }
    }

    @Override
    public SysResult<?> queryPromptDetail(ChatStageDetail detail) {
        log.info("查询prompt日志,conversationId:【{}】", detail.getConversationId());
        String conversationId = detail.getConversationId();
        if (StringUtils.isBlank(conversationId)){
            return SysResult.fail("会话id为空！");
        }
        Map<String, String> params = new HashMap<>();
        params.put("conversation_id", conversationId);
        Long callbackTimestamp = detail.getCallbackTimestamp();
        String s = null;
        try {
            String url = Constants.PROMPT_LOG_DOMAIN +"/logs";
            s = OkHttpClientManager.postRequest(url, params, null, 6000);
            log.info("查询prompt日志,conversationId:【{}】 返回结果:【{}】", conversationId, s);
            JSONObject resultObj = JSONObject.parseObject(s);
            int code = resultObj.getIntValue("code");
            if (code != 0){
                return SysResult.fail("查询prompt日志失败");
            }
            JSONArray dataArr = resultObj.getJSONArray("data");
            List<Object> resultData = new ArrayList<>();
            if (CollectionUtils.isEmpty(dataArr) || null == callbackTimestamp || callbackTimestamp <= 0){
                return SysResult.success(dataArr);
            }
            for (Object o : dataArr) {
                JSONObject jsonObject = JSONObject.parseObject(o.toString());
                String createTime = jsonObject.getString("create_time");
                if (null == createTime){
                    resultData.add(jsonObject);
                    continue;
                }
                // 过滤前后5分钟的数据
                Long millisecondTimestamp = DateTimeUtils.getMillisecondTimestamp(createTime);
                if (null == millisecondTimestamp){
                    resultData.add(jsonObject);
                    continue;
                }
                if (Math.abs(millisecondTimestamp - callbackTimestamp) > 5 * 60 * 1000){
                    continue;
                }
                resultData.add(jsonObject);
            }
            return SysResult.success(resultData);
        } catch (Exception e) {
            log.error("查询prompt日志异常", e);
        }
        return SysResult.fail("查询prompt日志失败");
    }

    public static String parseTitle(String input) {
        String titleKey = "\"title\":\"";
        int startIndex = input.indexOf(titleKey);
        if (startIndex == -1) {
            return null;
        }
        startIndex += titleKey.length();
        int endIndex = input.indexOf("\"", startIndex);
        if (endIndex == -1) {
            return null;
        }
        return input.substring(startIndex, endIndex);
    }
}
