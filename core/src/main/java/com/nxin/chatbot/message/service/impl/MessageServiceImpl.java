package com.nxin.chatbot.message.service.impl;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.GatewayService;
import com.nxin.chatbot.action.vo.WorkTaskParamRecord;
import com.nxin.chatbot.common.properties.UcProperties;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.McUtils;
import com.nxin.chatbot.common.utils.PhoneUtils;
import com.nxin.chatbot.common.utils.QlwHumanApiUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.domain.SmsMessageParams;
import com.nxin.chatbot.llm.domain.ZntAccountMessageParams;
import com.nxin.chatbot.llm.dto.message.AlarmMsgResultDto;
import com.nxin.chatbot.llm.dto.message.MessageHtml;
import com.nxin.chatbot.message.service.MessageService;
import com.nxin.common.constants.Constants;
import com.nxin.common.constants.RuntimeIdentity;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import java.util.*;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.collectingAndThen;
import static java.util.stream.Collectors.toCollection;

/**
 * @Description: 消息发送
 * @Author: wenyongyuan
 * @Date: 2023/12/27
 **/
@Service
@ConfigurationProperties(prefix = "mc")
@Data
@Slf4j
public class MessageServiceImpl implements MessageService {

    private static final int each_amount = 50;
    private static final String smsPrefix = "预警短信，";
    private static final String suffix = "请及时关注！";
    private static final String productPrefix = "生产提示内容如下：";
    private static final String warningPrefix = "生产预警内容如下：";

    private String certCode;
    private String host;

    @Resource
    private UcProperties ucProperties;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private GatewayService gatewayService;


    @Async("asyncServiceExecutor")
    @Override
    public void sendZntAndSmsMessage(String pigFarmName, AlarmMsgResultDto alarmMsgResultDto) {
        log.info("发送短信和智农通通知消息，pigFarmName:【{}】， alarmMsgResultDto：【{}】",
                pigFarmName, alarmMsgResultDto);
        String messagePrefix = alarmMsgResultDto.getMessagePrefix();
        if (StringUtils.isBlank(messagePrefix)) {
            messagePrefix = "";
        }
        try {
            HashMap<String, String> smsWarningMessageInfoMap = alarmMsgResultDto.getSmsWarningMessageInfoMap();
            HashMap<String, String> smsProductMessageInfoMap = alarmMsgResultDto.getSmsProductMessageInfoMap();
            HashMap<String, String> zntWarningMessageInfoMap = alarmMsgResultDto.getZntWarningMessageInfoMap();
            HashMap<String, String> zntProductMessageInfoMap = alarmMsgResultDto.getZntProductMessageInfoMap();
            // 增加信息前缀
            addValuePrefix(smsProductMessageInfoMap, productPrefix);
            addValuePrefix(zntProductMessageInfoMap, productPrefix);
            addValuePrefix(smsWarningMessageInfoMap, warningPrefix);
            addValuePrefix(zntWarningMessageInfoMap, warningPrefix);
            // 注意顺序
            Map<String, String> smsMessageInfoMap = mergeMaps(smsProductMessageInfoMap, smsWarningMessageInfoMap);
            if (!CollectionUtils.isEmpty(smsMessageInfoMap)) {
                // 合并相同的value减少发送次数
                Map<String, List<String>> resultMap = smsMessageInfoMap.entrySet().stream()
                        .collect(Collectors.groupingBy(Map.Entry::getValue,
                                Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
                for (Map.Entry<String, List<String>> entry : resultMap.entrySet()) {
                    String content = entry.getKey();
                    List<String> phones = entry.getValue();
                    sendSmsWithGroup(new HashSet<>(phones), smsPrefix + messagePrefix + content  + suffix);
                }
            }
            Map<String, String> zntMessageInfoMap = mergeMaps(zntProductMessageInfoMap, zntWarningMessageInfoMap);
            if (!CollectionUtils.isEmpty(zntMessageInfoMap)) {
                String title = "预警消息";
                // 合并相同的value减少发送次数
                Map<String, List<String>> resultMap = zntMessageInfoMap.entrySet().stream()
                        .collect(Collectors.groupingBy(Map.Entry::getValue,
                                Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
                for (Map.Entry<String, List<String>> entry : resultMap.entrySet()) {
                    String content = entry.getKey();
                    List<String> boIds = entry.getValue();
                    sendZntHtmlMessage(title,   messagePrefix  + content + suffix, boIds, Long.parseLong(Constants.PIG_HELPER_ACCOUNT_ID));
                }
            }
        } catch (RuntimeException e) {
            log.error("发送短信和智农通通知消息异常", e);
        }
    }


    @Override
    public JSONObject createTaskForProductionPrompt(String pigFarmName, AlarmMsgResultDto alarmMsgResultDto, HashMap<Long, JSONObject> userInfoMap, Long enterpriseId, String pigFarmId) {
        log.info("创建oa任务，pigFarmName:【{}】， alarmMsgResultDto：【{}】", pigFarmName, alarmMsgResultDto);
        JSONObject resultObj = new JSONObject();
        resultObj.put("content", "");
        resultObj.put("taskUrl", "");
        String messagePrefix = alarmMsgResultDto.getMessagePrefix();
        if (StringUtils.isBlank(messagePrefix)) {
            messagePrefix = "";
        }
        Long ownerId = null;
        // 如果是信农猪场默认指派人为王晟老师
        if ("2103231752110001077".equals(pigFarmId)){
            ownerId = 3232431L;
        }
        try {
            HashMap<String, String> zntProductMessageInfoMap = alarmMsgResultDto.getZntProductMessageInfoMap();
            // 增加信息前缀
            addValuePrefix(zntProductMessageInfoMap, productPrefix);
            Map<String, String> zntMessageInfoMap = mergeMaps(zntProductMessageInfoMap, new HashMap<>());
            if (!CollectionUtils.isEmpty(zntMessageInfoMap)) {
                String title = "生产提示 " + DateTimeUtils.dateFormat(new Date(), DateTimeUtils.DEFAULT_DATE_TIME_FORMAT);
                // 合并相同的value减少发送次数
                Map<String, List<String>> resultMap = zntMessageInfoMap.entrySet().stream()
                        .collect(Collectors.groupingBy(Map.Entry::getKey,
                                Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
                for (Map.Entry<String, List<String>> entry : resultMap.entrySet()) {
                    String userId = entry.getKey();
                    List<String> contents = entry.getValue();
                    String contentStr = String.join("，", contents);
                    JSONObject userInfo = userInfoMap.get(Long.parseLong(userId));
                    if (null == userInfo){
                        log.warn("用户：【{}】不存在！", userId);
                        continue;
                    }
                    if (null == ownerId){
                        ownerId = Long.parseLong(userId);
                    }
                    String userName = userInfo.getString("userName");
                    JSONObject extendItem = new JSONObject();
                    // 负责人
                    extendItem.put("ExtendType", "202002191742000011");
                    extendItem.put("ExtendValue", userId);
                    extendItem.put("ExtendValueName", userName);
                    // 只发一个
                    WorkTaskParamRecord workTaskParamRecord = new WorkTaskParamRecord(title,  contentStr + "请及时关注。", ownerId, enterpriseId, List.of(extendItem));
                    String workTask = gatewayService.createWorkTask(workTaskParamRecord, ownerId);
                    if (StringUtils.isNotBlank(workTask)){
                        resultObj.put("content", "工作任务创建成功,请登录企联网系统查看。");
                        resultObj.put("taskUrl", "https://as.nxin.com/manageEnt/default?iframeUrl=https://qlw.nxin.com/webview/task/#/index?v=15&appid=2109081936060000109");
                        return resultObj;
                    }
                }
            }
        } catch (RuntimeException e) {
            log.error("创建oa任务异常", e);
        }
        return new JSONObject();
    }


    @Override
    public String sendZntHtmlMessage(String title, String content, List<String> ids, Long accountId) {
        log.info("【智农通公众号消息】 html 类型，boIds:【{}】,content:【{}】, accountId:【{}】", ids, content, accountId);
        try {
            if (null == accountId){
                log.error("【智农通公众号消息】 html 类型异常, 公众号为空，content:【{}】",content);
                throw new RuntimeException("公众号为空!");
            }
            String url = host + "/message/sendSingle";
            MessageHtml messageHtml = new MessageHtml(title, content);
            List<MessageHtml> mesList = Collections.singletonList(messageHtml);
            String xml = McUtils.htmlMessageToXML(mesList, StringUtils.join(ids, ","), accountId.toString());
            String res = McUtils.postZntMessage(url, xml, certCode, Constants.MC_METRICS_SYSTEM_ID);
            log.info("【智农通公众号消息】 html 类型，返回结果: 【{}】", res);
            return res;
        } catch (RuntimeException e) {
            log.error("【智农通公众号消息】 html 类型异常", e);
            throw new RuntimeException("发送智农通公众号消息异常!");
        }
    }

    @Override
    public void sendSmsWithGroup(Set<String> phones, String content) {
        log.info("发送短信phones:【{}】,content:【{}】", phones, content);
        try {
            String join = String.join(",", phones);
            String mcSendSMSUrl = host + "/message/sendsmsCommon";
            String description = RuntimeIdentity.displayName();
            // 中商盛达:SELECTED_CHANNEL_3 创蓝：SELECTED_CHANNEL_10
            String businessChannel = "SELECTED_CHANNEL_3";
            String message = McUtils.packageParamMessage(content, join, description);
            String res = McUtils.sendSms(mcSendSMSUrl, message, businessChannel, Constants.MC_METRICS_SYSTEM_ID, certCode);
            log.info("发送短信phones:【{}】,返回结果：【{}】， message:【{}】", phones, res, message);
        } catch (RuntimeException e) {
            log.error("发送短信异常, phones:【{}】", phones, e);
        }
    }




    /**
     * 发送单条短信
     * @param content   短信内容
     * @param phoneSet  手机号
     * @return   发送结果
     */
    private SysResult<?> send(String content, HashSet<String> phoneSet){
        for (String s : phoneSet) {
            if (!PhoneUtils.verifyFormat(s)) {
                log.warn("手机号格式异常！cellPhone:【{}】", s);
                String msg = String.format("手机号：%s格式异常，暂无法发送！", s);
                return SysResult.fail(msg);
            }
        }
        String join = String.join(",", phoneSet);
        String mcSendSMSUrl = host + "/message/sendsmsCommon";
        // 中商盛达:SELECTED_CHANNEL_3 创蓝：SELECTED_CHANNEL_10
        String businessChannel = "SELECTED_CHANNEL_3";
        String message = McUtils.packageParamMessage(content, join, Constants.PROJECT_NAME);
        String res = McUtils.sendSms(mcSendSMSUrl, message, businessChannel, Constants.MC_METRICS_SYSTEM_ID, certCode);
        log.info("发送短信phones:【{}】,返回结果：【{}】， message:【{}】", join, res, message);
        JSONObject parse = JSONObject.parse(res);
        Integer code = parse.getInteger("result");
        if (code == 0) {
            String msg = String.format("短信已成功发送给%s", join);
            return SysResult.success(msg);
        }
        return SysResult.fail("短信发送失败，请稍后再试！");
    }

    @Override
    public SysResult<?> sendSmsWithNameOrPhone(SmsMessageParams smsMessageParams) {
        String content = smsMessageParams.getContent();
        if (StringUtils.isBlank(content)){
            log.info("短信内容为空，params:【{}】", smsMessageParams);
            return SysResult.fail("短信内容为空！");
        }
        HashSet<String> phoneSet;
        try {
            phoneSet = getPhoneSet(smsMessageParams);
        } catch (RuntimeException e) {
            log.error("发送短信异常", e);
            return SysResult.fail(e.getMessage());
        }
        return send(content, phoneSet);
    }
    @Override
    public SysResult<?> sendZntAccountMsgWithName(ZntAccountMessageParams zntAccountMessageParams) {
        String content = zntAccountMessageParams.getContent();
        if (StringUtils.isBlank(content)) {
            log.info("消息内容为空，params:【{}】", zntAccountMessageParams);
            return SysResult.fail("消息内容为空！");
        }
        HashSet<String> receiverBoIdSet;
        try {
            receiverBoIdSet = getBoIdSet(zntAccountMessageParams);
            // 获取需要给哪个公众号发
            String userId = zntAccountMessageParams.getUserId();
            Long accountId = Long.parseLong(Constants.PIG_HELPER_ACCOUNT_ID);
            DigitalHuman digitalHumanCacheByBoId = digitalHumanService.getDigitalHumanCacheByBoId(userId);
            if (digitalHumanCacheByBoId != null) {
                Long accountIdCache = digitalHumanCacheByBoId.getAccountId();
                if (accountIdCache != null) {
                    accountId = accountIdCache;
                }
            }
            String response = sendZntHtmlMessage("数字人消息", content, new ArrayList<>(receiverBoIdSet), accountId);
            JSONObject jsonObject = JSONObject.parseObject(response);
            if (Objects.equals(jsonObject.getString("result"), "0")) {
                return SysResult.success("发送成功！");
            } else {
                return SysResult.fail("发送失败！");
            }
        } catch (RuntimeException e) {
            log.error("发送智农通公众号消息异常", e);
            return SysResult.fail(e.getMessage());
        }

    }


    public  Map<String, String> mergeMaps(Map<String, String> map1, Map<String, String> map2) {
        Map<String, String> result = new HashMap<>(map1);
        for (Map.Entry<String, String> entry : map2.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (value != null) {
                String s = result.get(key);
                if (s != null){
                    s = s + value;
                    result.put(key, s);
                }else {
                    result.put(key, value);
                }
            }
        }
        return result;
    }

    public void addValuePrefix(Map<String, String> map, String prefix) {
        Set<Map.Entry<String, String>> entries = map.entrySet();
        for (Map.Entry<String, String> entry : entries) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (StringUtils.isNotBlank(value)){
                value = prefix + value;
                map.put(key, value);
            }
        }
    }

    /**
     * 获取手机号
     * @param smsMessageParams 短信参数
     * @return 手机号
     */
    private HashSet<String> getPhoneSet(SmsMessageParams smsMessageParams){
        String groupId = smsMessageParams.getGroupId();
        String name = smsMessageParams.getName();
        String cellPhone;
        String mobilePhone = smsMessageParams.getMobilePhone();
        if (StringUtils.isNotBlank(mobilePhone)) {
            return new HashSet<>(Arrays.asList(mobilePhone.split(",")));
        }
        SysResult<?> groupUserInfoResult = QlwHumanApiUtils.getGroupUserInfoList(groupId, name);
        if (groupUserInfoResult.getCode() != 0) {
            log.warn("根据姓名查询用户手机号异常，请稍后再试！groupId:【{}】,name:【{}】", groupId, name);
            throw new RuntimeException("根据姓名查询用户手机号异常，请稍后再试！");
        }
        Object data = groupUserInfoResult.getData();
        List<JSONObject> humanUserList = JSONArray.parseArray(data.toString(), JSONObject.class);
        if (CollectionUtils.isEmpty(humanUserList)) {
            log.warn("根据姓名查询用户手机号结果为空，请确认用户姓名！groupId:【{}】,name:【{}】", groupId, name);
            throw new RuntimeException("没有查询到该用户的手机号，无法发送！");
        }
        int size = humanUserList.size();
        // 如果没有重名 直接发送
        if (size == 1) {
            JSONObject jsonObject = humanUserList.getFirst();
            cellPhone = jsonObject.getString("CellPhone");
            HashSet<String> phoneSet = new HashSet<>();
            phoneSet.add(cellPhone);
            return phoneSet;
        } else {
            // 重名 根据用户中心返回的姓名 去重（企联网是模糊查询）
            HashSet<String> boIds = new HashSet<>();
            for (JSONObject jsonObject : humanUserList) {
                String userID = jsonObject.getString("UserID");
                boIds.add(userID);
            }
            // 去用户中心查询用户信息
            JSONArray batchUserInfo = ucProperties.reqBatchGetUserInfo(boIds);
            if (CollectionUtils.isEmpty(batchUserInfo)) {
                log.warn("查询用户中心信息为空，boIds：【{}】", boIds);
                throw new RuntimeException("没有查询到该用户的手机号，无法发送！");
            }
            List<JSONObject> userList = JSONArray.parseArray(batchUserInfo.toString(), JSONObject.class);
            // 根据id去重
            ArrayList<JSONObject> distinctUserList = userList.stream().collect(
                    collectingAndThen(toCollection(() -> new TreeSet<>(Comparator.comparing(item -> item.getLong("id")))), ArrayList::new));
            HashMap<String, JSONObject> matchedUser = new HashMap<>();
            for (JSONObject jsonObject : distinctUserList) {
                String realName = jsonObject.getString("realName");
                log.info("匹配，realName:【{}】, paramName:【{}】", realName, name);
                // 传入的姓名和用户中心的姓名匹配 则认为是需要发送短信的人
                // TODO 造一个数据
                if (name.equals(realName) || ("衡凤英".equals(name) && "封萍".equals(realName))) {
                    matchedUser.put(jsonObject.getString("mobilePhone"), jsonObject);
                }
            }
            if (CollectionUtils.isEmpty(matchedUser)) {
                log.warn("查询出多个用户 但是和用户中心真实姓名比对后，没有匹配上的人员，boIds：【{}】", boIds);
                throw new RuntimeException("没有查询到该用户的手机号，无法发送！");
            }
            List<String> list = matchedUser.keySet().stream().toList();
            if (matchedUser.size() > 1) {
                log.info("查询出多个用户，name:【{}】,size：【{}】", name, size);
                StringBuilder msg = new StringBuilder("查询出多个姓名为" + name + "的用户；");
                for (int i = 0; i < list.size(); i++) {
                    String s = list.get(i);
                    msg.append("第").append(i + 1).append("个，手机号：").append(s).append(";");
                }
                log.warn("查询出多个用户, msg:【{}】", msg);
                throw new RuntimeException(msg.toString());
            }
            cellPhone = list.getFirst();
        }
        HashSet<String> phoneSet = new HashSet<>();
        phoneSet.add(cellPhone);
        return phoneSet;

    }


    /**
     * 获取boId
     * @param zntAccountMessageParams
     * @return
     */
    private HashSet<String> getBoIdSet(ZntAccountMessageParams zntAccountMessageParams){
        String groupId = zntAccountMessageParams.getGroupId();
        String name = zntAccountMessageParams.getName();
        if (StringUtils.isBlank(name)){
            log.warn("根据姓名查询用户信息异常,name为空!");
            throw new RuntimeException("接受者姓名为空！");
        }
        String receiverUserId = zntAccountMessageParams.getReceiverUserId();
        if (StringUtils.isNotBlank(receiverUserId)) {
            return new HashSet<>(Arrays.asList(receiverUserId.split(",")));
        }
        SysResult groupUserInfoResult = QlwHumanApiUtils.getGroupUserInfoList(groupId, name);
        if (groupUserInfoResult.getCode() != 0) {
            log.warn("根据姓名查询用户信息异常，请稍后再试！groupId:【{}】,name:【{}】", groupId, name);
            throw new RuntimeException("根据姓名查询用户信息异常，请稍后再试！");
        }
        Object data = groupUserInfoResult.getData();
        List<JSONObject> humanUserList = JSONArray.parseArray(data.toString(), JSONObject.class);
        if (CollectionUtils.isEmpty(humanUserList)) {
            log.warn("根据姓名查询用户信息结果为空，请确认用户姓名！groupId:【{}】,name:【{}】", groupId, name);
            throw new RuntimeException("没有查询到该用户的信息，无法发送！");
        }
        int size = humanUserList.size();
        // 如果没有重名 直接发送
        if (size == 1) {
            JSONObject jsonObject = humanUserList.getFirst();
            receiverUserId = jsonObject.getString("UserID");
            HashSet<String> receiverSet = new HashSet<>();
            receiverSet.add(receiverUserId);
            return receiverSet;
        } else {
            // 重名 根据用户中心返回的姓名 去重（企联网是模糊查询）
            HashSet<String> boIds = new HashSet<>();
            for (JSONObject jsonObject : humanUserList) {
                String userID = jsonObject.getString("UserID");
                boIds.add(userID);
            }
            // 去用户中心查询用户信息
            JSONArray batchUserInfo = ucProperties.reqBatchGetUserInfo(boIds);
            if (CollectionUtils.isEmpty(batchUserInfo)) {
                log.warn("查询用户中心信息为空，boIds：【{}】", boIds);
                throw new RuntimeException("没有查询到该用户的手机号，无法发送！");
            }
            List<JSONObject> userList = JSONArray.parseArray(batchUserInfo.toString(), JSONObject.class);
            // 根据id去重
            ArrayList<JSONObject> distinctUserList = userList.stream().collect(
                    collectingAndThen(toCollection(() -> new TreeSet<>(Comparator.comparing(item -> item.getLong("id")))), ArrayList::new));
            HashMap<Long, JSONObject> matchedUser = new HashMap<>();
            for (JSONObject jsonObject : distinctUserList) {
                String realName = jsonObject.getString("realName");
                log.info("匹配，realName:【{}】, paramName:【{}】", realName, name);
                // 传入的姓名和用户中心的姓名匹配 则认为是需要发送短信的人
                if (name.equals(realName)) {
                    matchedUser.put(jsonObject.getLong("id"), jsonObject);
                }
            }
            if (CollectionUtils.isEmpty(matchedUser)) {
                log.warn("查询出多个用户 但是和用户中心真实姓名比对后，没有匹配上的人员，boIds：【{}】", boIds);
                throw new RuntimeException("没有查询到该用户的信息，无法发送！");
            }
            List<Long> list = matchedUser.keySet().stream().toList();
            if (matchedUser.size() > 1) {
                log.info("查询出多个用户，name:【{}】,size：【{}】", name, size);
                StringBuilder msg = new StringBuilder("查询出多个姓名为" + name + "的用户；");
                for (int i = 0; i < list.size(); i++) {
                    JSONObject jsonObject = matchedUser.get(list.get(i));
                    String phone = jsonObject.getString("mobilePhone");
                    msg.append("第").append(i + 1).append("个，手机号：").append(phone).append(";");
                }
                log.warn("查询出多个用户, msg:【{}】", msg);
                throw new RuntimeException(msg.toString());
            }
            receiverUserId = list.getFirst().toString();
        }
        HashSet<String> receiverSet = new HashSet<>();
        receiverSet.add(receiverUserId);
        return receiverSet;

    }




}


