package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.constants.AlarmMessageConstant;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.qlw.FarmUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.action.enums.AlarmSendResultDescEnum;
import com.nxin.chatbot.action.service.PigFarmAlarmMsgService;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.llm.domain.AlarmMessageParams;
import com.nxin.chatbot.llm.dto.PigFarmUserInfo;
import com.nxin.chatbot.llm.dto.message.AlarmMessageDto;
import com.nxin.chatbot.llm.dto.message.AlarmMsgResultDto;
import com.nxin.chatbot.message.service.MessageService;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.service.SysDictTypeService;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @Description: 猪场预警信息
 * @Author: wenyongyuan
 * @Date: 2023/12/29
 **/
@Service
@Slf4j
public class PigFarmAlarmMsgServiceImpl implements PigFarmAlarmMsgService {
    private static final Pattern MATH_PATTERN = Pattern.compile("\\d");

    @Resource
    private MessageService messageService;
    @Resource
    private RedisCache redisCache;
    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;
    @Resource
    private SysDictTypeService sysDictTypeService;


    @Override
    public SysResult<?> sendAlarmMessage(AlarmMessageParams alarmMessageParams) {
        String enterpriseId = alarmMessageParams.getEnterpriseId();
        JSONArray resultObj = new JSONArray();
        JSONObject resultItemObj = new JSONObject();
        resultItemObj.put("alarmMessage", "");
        if (StringUtils.isBlank(enterpriseId)) {
            log.info("发送预警信息企业id为空，params:【{}】", alarmMessageParams);
            resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_ENTERPRISE_INFO.getName());
            resultObj.add(resultItemObj);
            return SysResult.success(resultObj);
        }
        AlarmMsgResultDto alarmMsgResultDto = new AlarmMsgResultDto();
        //猪场名称
        String pigfarmname = "数智猪场";
        String pigFarmId = "2103231752110001077";
        // 走mock
        boolean mock = isMock(alarmMessageParams);
        log.info("预警信息数据是否走mock数据：【{}】, param:【{}】", mock, alarmMessageParams);
        if (mock) {
            String productMessage = "待配警告5，分娩警告1";
            String warningMessage = "上产床1，待分娩2";
            String productEarNumber = "待配警告:[XN1100,XN1086,XN1069,XN1087,XN1097],分娩警告:[XN1082]";
            String warningEarNumber = "上产床:[XN0007],待分娩:[XN0012,XN0016]";
            // 先获取如果为空再使用mock msg
//            JSONArray jsonArray = metabaseCategoryService.selectFarmAlarm(alarmMessageParams);
//            if (!CollectionUtils.isEmpty(jsonArray)) {
//                // 获取猪场信息
//                JSONObject jsonObject = JSONObject.parseObject(jsonArray.get(0).toString());
//                productMessage = jsonObject.getString("pigfarm_productprompt_detail");
//                warningMessage = jsonObject.getString("pigfarm_productwarning_detail");
//                pigFarmId = jsonObject.getString("pigFarmId");
//                pigfarmname = jsonObject.getString("pigfarmname");
//            }
            // 组织返回给chatbot消息
            AlarmMessageDto alarmMessageDto = handleReturnChatBotMsgDesc(productMessage, warningMessage, productEarNumber, warningEarNumber, pigfarmname);
            String messageDesc = handleMsgDesc(alarmMessageDto);
            resultItemObj.put("alarmMessage", messageDesc);
            alarmMsgResultDto = mockAlarmMsgData(productMessage, warningMessage, alarmMessageParams.getUserId());
            alarmMsgResultDto.setMessagePrefix(alarmMessageDto.getMessagePrefix());
        } else {
            JSONArray jsonArray = metabaseCategoryService.selectFarmAlarm(alarmMessageParams);
            if (CollectionUtils.isEmpty(jsonArray)) {
                log.info("发送预警信息,没有查询到预警信息，params:【{}】", alarmMessageParams);
                resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_ALARM.getName());
                resultObj.add(resultItemObj);
                return SysResult.success(resultObj);
            }
            // 获取猪场信息
            JSONObject jsonObject = JSONObject.parseObject(jsonArray.get(0).toString());
            // 生产提示
            String productMessage = jsonObject.getString("pigfarm_productprompt_detail");
            // 预警提示
            String warningMessage = jsonObject.getString("pigfarm_productwarning_detail");
            // 生产耳号
            String productEarNumber = jsonObject.getString("pigfarm_productprompt_detail_pignames");
            //预警耳号
            String warningEarNumber = jsonObject.getString("pigfarm_productwarning_detail_pignames");

            pigFarmId = jsonObject.getString("pigFarmId");
            pigfarmname = jsonObject.getString("pigfarmname");
            if (StringUtils.isBlank(productMessage) && StringUtils.isBlank(warningMessage)) {
                log.warn("发送预警信息,预警信息描述为空，result:【{}】", jsonObject);
                resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_ALARM.getName());
                resultObj.add(resultItemObj);
                return SysResult.success(resultObj);
            }
            // 组织返回给chatbot消息
            AlarmMessageDto alarmMessageDto = handleReturnChatBotMsgDesc(productMessage, warningMessage, productEarNumber, warningEarNumber, pigfarmname);
            String messageDesc = handleMsgDesc(alarmMessageDto);
            resultItemObj.put("alarmMessage", messageDesc);
            boolean canSend = dayTimesLimitCheck(pigFarmId, pigfarmname);
            if (!canSend) {
                resultItemObj.put("sendResult", AlarmSendResultDescEnum.DAY_LIMIT.getName());
                resultObj.add(resultItemObj);
                return SysResult.success(resultObj);
            }
            // =========  标准版 start ===========
            // 演示数据  pigfarmId 2105191446220001076  enterpriseId: 1804828
//            List<PigFarmUserInfo> pigFarmUserInfosOfStandard = FarmUtils.selectWarnPromptNotifierOfStandard("1804828");
            List<PigFarmUserInfo> pigFarmUserInfosOfStandard = FarmUtils.selectWarnPromptNotifierOfStandard(enterpriseId);
            // 警告名称：[user]
//            getEachAlarmUserMap("2105191446220001076", pigFarmUserInfosOfStandard, userMapOfStandard);
            HashMap<String, JSONArray> userMapOfStandard = getEachAlarmUserMap(pigFarmId, pigFarmUserInfosOfStandard);
            packageMessageInfo(alarmMsgResultDto, alarmMessageDto, userMapOfStandard);
            // =========  标准版 end ===========
            // ========= 集团版 start ==========
            // 演示数据  pigfarmId 2105191446220001076  enterpriseId: 1955730
            List<PigFarmUserInfo> pigFarmUserInfosOfPro = FarmUtils.selectWarnPromptNotifierOfPro(enterpriseId);
//            List<PigFarmUserInfo> pigFarmUserInfosOfPro = FarmUtils.selectWarnPromptNotifierOfPro("1955730");
//            getEachAlarmUserMap("2208151615480000076", pigFarmUserInfosOfPro, alarmUserMapOfPro);
            HashMap<String, JSONArray> alarmUserMapOfPro =  getEachAlarmUserMap(pigFarmId, pigFarmUserInfosOfPro);
            packageMessageInfo(alarmMsgResultDto, alarmMessageDto, alarmUserMapOfPro);
            // ========= 集团版 end ==========
            // 组装返回给大模型的sendResult
            packSendResultDesc(alarmMsgResultDto, alarmMessageDto,"发送");
            alarmMsgResultDto.setMessagePrefix(alarmMessageDto.getMessagePrefix());
        }
        if (CollectionUtils.isEmpty(alarmMsgResultDto.getSmsWarningMessageInfoMap()) && CollectionUtils.isEmpty(alarmMsgResultDto.getSmsProductMessageInfoMap())
                && CollectionUtils.isEmpty(alarmMsgResultDto.getZntWarningMessageInfoMap()) && CollectionUtils.isEmpty(alarmMsgResultDto.getZntProductMessageInfoMap())) {
            log.warn("企业：【{}】没有设置对应的人员，无需发送预警信息", enterpriseId);
            resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_USER.getName());
            resultObj.add(resultItemObj);
            return SysResult.success(resultObj);
        }
        messageService.sendZntAndSmsMessage(pigfarmname, alarmMsgResultDto);
        resultItemObj.put("sendResult", alarmMsgResultDto.getSendResultDesc());
        resultObj.add(resultItemObj);
        return SysResult.success(resultObj);
    }

    /**
     * 获取人员信息
     * @param userMapOfStandard
     * @param alarmUserMapOfPro
     * @return
     */
    private static HashMap<Long, JSONObject> getUserInfo(HashMap<String, JSONArray> userMapOfStandard, HashMap<String, JSONArray> alarmUserMapOfPro) {
        // 获取人员信息
        HashMap<Long, JSONObject> userInfoMap = new HashMap<>();
        for (Map.Entry<String, JSONArray> entry : userMapOfStandard.entrySet()) {
            entry.getValue().forEach(o -> {
                userInfoMap.put(JSONObject.parseObject(o.toString()).getLong("userId"), JSONObject.parseObject(o.toString()));
            });
        }
        for (Map.Entry<String, JSONArray> entry : alarmUserMapOfPro.entrySet()) {
            entry.getValue().forEach(o -> {
                userInfoMap.put(JSONObject.parseObject(o.toString()).getLong("userId"), JSONObject.parseObject(o.toString()));
            });
        }
        return userInfoMap;
    }

    /**
         * 获取生产提示并创建任务
         *
         * @param alarmMessageParams
         * @return
         */
        @Override
        public SysResult<?> getProductPromptAndCreateTask(AlarmMessageParams alarmMessageParams) {
            log.info("获取生产提示并创建任务，请求参数：[{}]", alarmMessageParams);
            String enterpriseId = alarmMessageParams.getEnterpriseId();
            JSONArray resultObj = new JSONArray();
            JSONObject resultItemObj = new JSONObject();
            resultItemObj.put("alarmMessage", "");
            if (StringUtils.isBlank(enterpriseId)) {
                log.info("发送预警信息企业id为空，params:【{}】", alarmMessageParams);
                resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_ENTERPRISE_INFO.getName());
                resultObj.add(resultItemObj);
                return SysResult.success(resultObj);
            }
            AlarmMsgResultDto alarmMsgResultDto = new AlarmMsgResultDto();
            HashMap<Long, JSONObject> userInfoMap = new HashMap<>();
            //猪场名称
            String pigfarmname = "数智猪场";
            String pigFarmId = "2103231752110001077";
            // 走mock
            boolean mock = isMock(alarmMessageParams);
            log.info("预警信息数据是否走mock数据：【{}】, param:【{}】", mock, alarmMessageParams);
            if (mock) {
                String productMessage = "待配警告5，分娩警告1";
                String warningMessage = "上产床1，待分娩2";
                String productEarNumber = "待配警告:[XN1100,XN1086,XN1069,XN1087,XN1097],分娩警告:[XN1082]";
                String warningEarNumber = "上产床:[XN0007],待分娩:[XN0012,XN0016]";
                // 先获取如果为空再使用mock msg
//            JSONArray jsonArray = metabaseCategoryService.selectFarmAlarm(alarmMessageParams);
//            if (!CollectionUtils.isEmpty(jsonArray)) {
//                // 获取猪场信息
//                JSONObject jsonObject = JSONObject.parseObject(jsonArray.get(0).toString());
//                productMessage = jsonObject.getString("pigfarm_productprompt_detail");
//                warningMessage = jsonObject.getString("pigfarm_productwarning_detail");
//                pigFarmId = jsonObject.getString("pigFarmId");
//                pigfarmname = jsonObject.getString("pigfarmname");
//            }
                // 组织返回给chatbot消息
                AlarmMessageDto alarmMessageDto = handleReturnChatBotMsgDesc(productMessage, warningMessage, productEarNumber, warningEarNumber, pigfarmname);
                String messageDesc = handleMsgDesc(alarmMessageDto);
                resultItemObj.put("alarmMessage", messageDesc);
                alarmMsgResultDto = mockAlarmMsgData(productMessage, warningMessage, alarmMessageParams.getUserId());
                alarmMsgResultDto.setMessagePrefix(alarmMessageDto.getMessagePrefix());
            } else {
                JSONArray jsonArray = metabaseCategoryService.selectFarmAlarm(alarmMessageParams);
                if (CollectionUtils.isEmpty(jsonArray)) {
                    log.info("发送预警信息,没有查询到预警信息，params:【{}】", alarmMessageParams);
                    resultItemObj.put("sendResult", AlarmSendResultDescEnum.NO_ALARM.getName());
                    resultObj.add(resultItemObj);
                    return SysResult.success(resultObj);
                }
                // 获取猪场信息
                JSONObject jsonObject = JSONObject.parseObject(jsonArray.getFirst().toString());
                // 生产提示
                String productMessage = jsonObject.getString("pigfarm_productprompt_detail");
                // 生产耳号
                String productEarNumber = jsonObject.getString("pigfarm_productprompt_detail_pignames");
                pigFarmId = jsonObject.getString("pigFarmId");
                pigfarmname = jsonObject.getString("pigfarmname");
                // 组织返回给chatbot消息
                AlarmMessageDto alarmMessageDto = handleReturnChatBotMsgDesc(productMessage, null,  productEarNumber, null, pigfarmname);
                String messageDesc = handleMsgDesc(alarmMessageDto);
                resultItemObj.put("alarmMessage", messageDesc);
                // =========  标准版 start ===========
                List<PigFarmUserInfo> pigFarmUserInfosOfStandard = FarmUtils.selectWarnPromptNotifierOfStandard(enterpriseId);
                HashMap<String, JSONArray> userMapOfStandard = getEachAlarmUserMap(pigFarmId, pigFarmUserInfosOfStandard);
                packageMessageInfo(alarmMsgResultDto, alarmMessageDto, userMapOfStandard);
                // =========  标准版 end ===========
                // ========= 集团版 start ==========
                List<PigFarmUserInfo> pigFarmUserInfosOfPro = FarmUtils.selectWarnPromptNotifierOfPro(enterpriseId);
                HashMap<String, JSONArray>  alarmUserMapOfPro = getEachAlarmUserMap(pigFarmId, pigFarmUserInfosOfPro);
                packageMessageInfo(alarmMsgResultDto, alarmMessageDto, alarmUserMapOfPro);
                // ========= 集团版 end ==========
                // 组装返回给大模型的sendResult
                packSendResultDesc(alarmMsgResultDto, alarmMessageDto, "指派");
                alarmMsgResultDto.setMessagePrefix(alarmMessageDto.getMessagePrefix());
                userInfoMap =  getUserInfo(userMapOfStandard, alarmUserMapOfPro);
            }
            JSONObject taskResult = messageService.createTaskForProductionPrompt(pigfarmname, alarmMsgResultDto, userInfoMap, Long.valueOf(enterpriseId), alarmMessageParams.getPigFarmId());
            resultItemObj.put("sendResult", alarmMsgResultDto.getSendResultDesc());
            resultItemObj.put("content", taskResult.getString("content"));
            resultItemObj.put("taskUrl", taskResult.getString("taskUrl"));
            resultObj.add(resultItemObj);
            return SysResult.success(resultObj);
        }



    private String handleMsgDesc(AlarmMessageDto alarmMessageDto) {
        String messageDesc = alarmMessageDto.getMessagePrefix();
        // 注意顺序
        if (StringUtils.isNotBlank(alarmMessageDto.getProductMessageDesc())) {
            messageDesc += alarmMessageDto.getProductMessageDesc();
        }
        if (StringUtils.isNotBlank(alarmMessageDto.getWarningMessageDesc())) {
            messageDesc += alarmMessageDto.getWarningMessageDesc();
        }
        if (StringUtils.isNotBlank(alarmMessageDto.getProductEarNumber())){
           messageDesc+= "生产提示猪只耳号详情："+ alarmMessageDto.getProductEarNumber() +"；";
        }
        if (StringUtils.isNotBlank(alarmMessageDto.getWarningEarNumber())){
            messageDesc+= "生产预警猪只耳号详情："+ alarmMessageDto.getWarningEarNumber() +"；";
        }
        return messageDesc;
    }

    /**
     * 是否走mock数据
     * @param alarmMessageParams
     * @return
     */
    private boolean isMock(AlarmMessageParams alarmMessageParams) {
        String property = ConfigService.getAppConfig().getProperty("mock.pigfarm.warning", "0");
        if ("1".equals(property)){
            return true;
        }
        String boIdListStr = ConfigService.getAppConfig().getProperty("alarm.message.bo.id.list", null);
        String userId = alarmMessageParams.getUserId();
        if (StringUtils.isNotBlank(userId) && StringUtils.isNotBlank(boIdListStr) ){
            String[] split = boIdListStr.split(",");
            for (String s : split) {
                if (s.equals(userId)){
                   return true;
                }
            }

        }
        return false;
    }

    /**
     * 获取信息和user map
     * 警告名称：[user]
     *
     * @param pigFarmId
     * @param pigFarmUserInfos
     */
    private HashMap<String, JSONArray> getEachAlarmUserMap(String pigFarmId, List<PigFarmUserInfo> pigFarmUserInfos) {
        HashMap<String, JSONArray> userMap = new HashMap<>();
        PigFarmUserInfo pigFormUserInfo = null;
        if (CollectionUtils.isEmpty(pigFarmUserInfos)) {
            return userMap;
        }
        for (PigFarmUserInfo pigFarmUserInfo : pigFarmUserInfos) {
            if (pigFarmId.equals(pigFarmUserInfo.getPigFarmId())) {
                pigFormUserInfo = pigFarmUserInfo;
                break;
            }
        }
        // 如果都没有配置 默认取第一个
        if (null == pigFormUserInfo) {
            log.warn("猪场【{}】没有设置对应的人员，默认取该企业第一个猪场的预警人员信息", pigFarmId);
            pigFormUserInfo = pigFarmUserInfos.getFirst();
        }
        if (pigFormUserInfo != null) {
            JSONObject info = pigFormUserInfo.getInfo();
            Collection<Object> values = info.values();
            for (Object value : values) {
                JSONObject item = JSONObject.parseObject(value.toString());
                String alarmName = item.getString("name");
                JSONArray users = item.getJSONArray("users");
                userMap.put(alarmName, users);
            }
        }
        return userMap;
    }

    /**
     * mock数据
     *
     * @param productMessage
     * @param warningMessage
     * @return
     */
    private AlarmMsgResultDto mockAlarmMsgData(String productMessage, String warningMessage, String userId) {
        HashMap<String, String> smsWarningMessageInfoMap = new HashMap<>();
        HashMap<String, String> smsProductMessageInfoMap = new HashMap<>();
        HashMap<String, String> zntWarningMessageInfoMap = new HashMap<>();
        HashMap<String, String> zntProductMessageInfoMap = new HashMap<>();
        JSONArray jsonArray = AlarmMessageConstant.DEFAULT_MESSAGE_USER_INFO.get(userId);
        JSONObject proUserInfo = JSONObject.parseObject(jsonArray.get(0).toString());
        JSONObject warningUserInfo = JSONObject.parseObject(jsonArray.get(1).toString());
        smsProductMessageInfoMap.put(proUserInfo.getString("phone"), "待配警告5个；");
        smsWarningMessageInfoMap.put(warningUserInfo.getString("phone"), "上产床1个；");
        zntProductMessageInfoMap.put(proUserInfo.getString("userId"), "待配警告5个；");
        zntWarningMessageInfoMap.put(warningUserInfo.getString("userId"), "上产床1个；");
        AlarmMsgResultDto alarmMsgResultDto = new AlarmMsgResultDto();
        alarmMsgResultDto.setSmsWarningMessageInfoMap(smsWarningMessageInfoMap);
        alarmMsgResultDto.setSmsProductMessageInfoMap(smsProductMessageInfoMap);
        alarmMsgResultDto.setZntProductMessageInfoMap(zntProductMessageInfoMap);
        alarmMsgResultDto.setZntWarningMessageInfoMap(zntWarningMessageInfoMap);
        //  String productMessage = "待配警告35，分娩警告31";
        //  String warningMessage = "待配种36，上产床25，待分娩31";
        // 待配种的55个警告信息已发给配怀组人员：赵万冬、刘嘉欣、赵家仁、薛素武；分娩的22个警告信息已发送给分娩组人员：程大东、刘小倩、张晓东；
        String desc = "待配警告5个已发送配怀组人员："+proUserInfo.getString("userName")+"、刘嘉欣；分娩警告1个已发送给分娩组人员：刘雪；"+"上产床警告1个已发送给上产床组人员："
                + warningUserInfo.getString("userName")+"、张晓东；待分娩警告2个已发送给待分娩组人员：刘伟；";
        alarmMsgResultDto.setSendResultDesc(desc);
        return alarmMsgResultDto;
    }

    /**
     * 校验猪场预警消息每天发送次数
     *
     * @param pigFarmId
     * @return
     */
    private boolean dayTimesLimitCheck(String pigFarmId, String pigFarmName) {
        if (StringUtils.isBlank(pigFarmId)) {
            return false;
        }
        String cacheKey = RedisConstants.ALARM_DAY_TIMES_LIMIT + pigFarmId;
        Long increment = redisCache.increment(cacheKey);
        if (null == increment) {
            return true;
        }
        if (increment == 1) {
            long tomorrowStartGapSecond = DateTimeUtils.getTomorrowStartGapSecond();
            redisCache.expire(cacheKey, tomorrowStartGapSecond);
        }
        if (increment > Integer.parseInt(Constants.ALARM_MESSAGE_DAY_TIMES_LIMIT)) {
            log.info("猪场：【{}:{}】已经超过每日发送预警次数限制", pigFarmName, pigFarmId);
            return false;
        }
        return true;
    }

    /**
     * 处理预警信
     *
     * @param productMessage
     * @param warningMessage
     * @param pigfarmname
     */
    private AlarmMessageDto handleReturnChatBotMsgDesc(String productMessage, String warningMessage, String productEarNumber, String warningEarNumber, String pigfarmname) {
        StringBuilder warningMessageBuilder = new StringBuilder();
        StringBuilder productMessageBuilder = new StringBuilder();
        AlarmMessageDto alarmMessageDto = new AlarmMessageDto();
        if (null == pigfarmname) {
            pigfarmname = "";
        }
        // desc前缀
        LocalDateTime currentTime = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        String formattedTime = currentTime.format(formatter);
        String contentPrefix = "日期：" + formattedTime + "，猪场：" + pigfarmname + "。";
        alarmMessageDto.setMessagePrefix(contentPrefix);
        // 生产提示
        if (StringUtils.isNotBlank(productMessage)) {
            String[] split = productMessage.split(",");
            productMessageBuilder.append("生产提示：");
            alarmMessageDto.setProductMessageList(Arrays.asList(split));
            List<String> productMessageList = alarmMessageDto.getProductMessageList();
            HashMap<String, String> productNameAndAmountMap = getEachAlarmNameAndAmountMap(productMessageList);
            alarmMessageDto.setProductNameCountMap(productNameAndAmountMap);
            for (String productName : productNameAndAmountMap.keySet()) {
                productMessageBuilder.append(productName).append(productNameAndAmountMap.get(productName)).append("个").append("；");
            }
            alarmMessageDto.setProductMessageDesc(productMessageBuilder.toString());
        }
        // 生产预警
        if (StringUtils.isNotBlank(warningMessage)) {
            String[] split = warningMessage.split(",");
            warningMessageBuilder.append("生产预警:");
            alarmMessageDto.setWarningMessageList(Arrays.asList(split));
            List<String> warningMessageList = alarmMessageDto.getWarningMessageList();
            HashMap<String, String> warningNameAndAmountMap = getEachAlarmNameAndAmountMap(warningMessageList);
            alarmMessageDto.setWarningNameCountMap(warningNameAndAmountMap);
            for (String warningName : warningNameAndAmountMap.keySet()) {
                warningMessageBuilder.append(warningName).append(warningNameAndAmountMap.get(warningName)).append("个").append("；");
            }
            alarmMessageDto.setWarningMessageDesc(warningMessageBuilder.toString());
        }
        alarmMessageDto.setProductEarNumber(productEarNumber);
        alarmMessageDto.setWarningEarNumber(warningEarNumber);
        return alarmMessageDto;
    }

    // 预警名称：预警数量
    private HashMap<String, String> getEachAlarmNameAndAmountMap(List<String> productMessageList) {
        HashMap<String, String> nameAndCountMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(productMessageList)) {
            for (String s : productMessageList) {
                Matcher matcher = MATH_PATTERN.matcher(s);
                if (matcher.find()) {
                    int start = matcher.start();
                    nameAndCountMap.put(s.substring(0, start), s.substring(start));
                } else {
                    nameAndCountMap.put(s, "0");
                }
            }
        }
        return nameAndCountMap;
    }

    /**
     * 组装发送内容
     *
     * @param alarmMsgResultDto
     * @param alarmMessageDto
     * @param alarmUserMapOfStandard
     */
    private void packageMessageInfo(AlarmMsgResultDto alarmMsgResultDto, AlarmMessageDto alarmMessageDto, HashMap<String, JSONArray> alarmUserMapOfStandard) {
        // phone:message(短信)
        HashMap<String, String> smsWarningMessageInfoMap = alarmMsgResultDto.getSmsWarningMessageInfoMap();
        HashMap<String, String> smsProductMessageInfoMap = alarmMsgResultDto.getSmsProductMessageInfoMap();
        // userId:message(znt消息)
        HashMap<String, String> zntWarningMessageInfoMap = alarmMsgResultDto.getZntWarningMessageInfoMap();
        HashMap<String, String> zntProductMessageInfoMap = alarmMsgResultDto.getZntProductMessageInfoMap();
        HashMap<String, HashSet<String>> productMessageUserNameMap = alarmMsgResultDto.getProductMessageUserNameMap();
        HashMap<String, HashSet<String>> warningMessageUserNameMap = alarmMsgResultDto.getWarningMessageUserNameMap();
        // 生产预警
        HashMap<String, String> warningNameCountMap = alarmMessageDto.getWarningNameCountMap();
        if (!CollectionUtils.isEmpty(warningNameCountMap)) {
            for (String name : warningNameCountMap.keySet()) {
                JSONArray userList = alarmUserMapOfStandard.get(name);
                if (CollectionUtils.isEmpty(userList)) {
                    continue;
                }
                // sms
                getSmsMessage(userList, smsWarningMessageInfoMap, warningNameCountMap, name);
                // znt
                getZntMessage(userList, zntWarningMessageInfoMap, warningNameCountMap, name);
                // message: userName
                warningMessageUserNameMap =  getMessageUserNameMessage(userList, warningMessageUserNameMap, name);
            }
        }
        //生产提示
        HashMap<String, String> productNameCountMap = alarmMessageDto.getProductNameCountMap();
        if (!CollectionUtils.isEmpty(productNameCountMap)) {
            for (String name : productNameCountMap.keySet()) {
                // 人员列表
                JSONArray userList = alarmUserMapOfStandard.get(name);
                if (CollectionUtils.isEmpty(userList)) {
                    continue;
                }
                // sms
                getSmsMessage(userList, smsProductMessageInfoMap, productNameCountMap, name);
                // znt
                getZntMessage(userList, zntProductMessageInfoMap, productNameCountMap, name);
                // message: userName
                productMessageUserNameMap = getMessageUserNameMessage(userList, productMessageUserNameMap, name);

            }
        }
        alarmMsgResultDto.setSmsWarningMessageInfoMap(smsWarningMessageInfoMap);
        alarmMsgResultDto.setSmsProductMessageInfoMap(smsProductMessageInfoMap);
        alarmMsgResultDto.setZntWarningMessageInfoMap(zntWarningMessageInfoMap);
        alarmMsgResultDto.setZntProductMessageInfoMap(zntProductMessageInfoMap);
        alarmMsgResultDto.setProductMessageUserNameMap(productMessageUserNameMap);
        alarmMsgResultDto.setWarningMessageUserNameMap(warningMessageUserNameMap);
    }

    private void getSmsMessage(JSONArray userList, HashMap<String, String> smsMessageMap, HashMap<String, String> alarmNameCountMap, String name) {
        if (CollectionUtils.isEmpty(userList)) {
            return;
        }
        for (Object o : userList) {
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            String tel = jsonObject1.getString("tel");
            String smsMessage = smsMessageMap.get(tel);
            StringBuilder smsBuilder = new StringBuilder();
            if (StringUtils.isNotBlank(smsMessage)) {
                // 如果之前的预警消息已经包含该预警则排除
                if (smsMessage.contains(name)) {
                    continue;
                } else {
                    smsBuilder.append(smsMessage);
                }
            }
            StringBuilder msgSms = smsBuilder.append(name).append("：").append(alarmNameCountMap.get(name)).append("个").append("；");
            smsMessageMap.put(tel, msgSms.toString());
        }
    }


    private HashMap<String,HashSet<String>>  getMessageUserNameMessage(JSONArray userList, HashMap<String,HashSet<String>> messageUserNameMap, String messageName) {
        if (CollectionUtils.isEmpty(userList)) {
            return messageUserNameMap;
        }
        HashSet<String> userNameSet = messageUserNameMap.get(messageName);
        if (CollectionUtils.isEmpty(userNameSet)){
            userNameSet = new HashSet<>();
        }
        for (Object o : userList) {
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            String userName = jsonObject1.getString("userName");
            if (StringUtils.isBlank(userName)){
                continue;
            }
            boolean contains = userNameSet.contains(userName);
            if (contains){
                continue;
            }
            userNameSet.add(userName);
            messageUserNameMap.put(messageName, userNameSet);
        }
        return messageUserNameMap;
    }

    private void getZntMessage(JSONArray userList, HashMap<String, String> zntMessageMap, HashMap<String, String> alarmNameCountMap, String name) {
        if (CollectionUtils.isEmpty(userList)) {
            return;
        }
        for (Object o : userList) {
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            // 智农通
            String userId = jsonObject1.getString("userId");
            String zntMessage = zntMessageMap.get(userId);
            StringBuilder zntBuilder = new StringBuilder();
            if (StringUtils.isNotBlank(zntMessage)) {
                if (zntMessage.contains(name)) {
                    continue;
                } else {
                    zntBuilder.append(zntMessage);
                }
            }
            StringBuilder msgZnt = zntBuilder.append(name).append("：").append(alarmNameCountMap.get(name)).append("个").append("；");
            zntMessageMap.put(userId, msgZnt.toString());
        }
    }

    /**
     * 组装返回给大模型的sendResultDesc
     * @param alarmMsgResultDto
     * @param alarmMessageDto
     */
    private void packSendResultDesc(AlarmMsgResultDto alarmMsgResultDto, AlarmMessageDto alarmMessageDto,String handleName){
        HashMap<String, HashSet<String>> warningMessageUserNameMap = alarmMsgResultDto.getWarningMessageUserNameMap();
        HashMap<String, HashSet<String>> productMessageUserNameMap = alarmMsgResultDto.getProductMessageUserNameMap();
        if (CollectionUtils.isEmpty(warningMessageUserNameMap) && CollectionUtils.isEmpty(productMessageUserNameMap)){
            alarmMsgResultDto.setSendResultDesc(AlarmSendResultDescEnum.NO_USER.getName());
            return;
        }
        StringBuilder desc  = new StringBuilder();
        HashMap<String, String> warningNameCountMap = alarmMessageDto.getWarningNameCountMap();
        if (!CollectionUtils.isEmpty(warningNameCountMap)){
            for (String messageInfo : warningMessageUserNameMap.keySet()) {
                HashSet<String> userNameSet = warningMessageUserNameMap.get(messageInfo);
                if (CollectionUtils.isEmpty(userNameSet)){
                    continue;
                }
                String count = warningNameCountMap.get(messageInfo);
                if (StringUtils.isBlank(count)){
                    continue;
                }
                desc.append(messageInfo).append(count).append("个已").append(handleName).append("给").append(messageInfo).append("组人员：").append(String.join("、", userNameSet)).append("；");
            }
        }
        HashMap<String, String> productNameCountMap = alarmMessageDto.getProductNameCountMap();
        if (!CollectionUtils.isEmpty(productNameCountMap)){
            for (String messageInfo : productMessageUserNameMap.keySet()) {
                HashSet<String> userNameSet = productMessageUserNameMap.get(messageInfo);
                if (CollectionUtils.isEmpty(userNameSet)){
                    continue;
                }
                String count = productNameCountMap.get(messageInfo);
                if (StringUtils.isBlank(count)){
                    continue;
                }
                desc.append(messageInfo).append(count).append("个已").append(handleName).append("给").append(messageInfo).append("组人员：").append(String.join("、", userNameSet)).append("；");

            }
        }
        alarmMsgResultDto.setSendResultDesc(desc.toString());

    }

}
