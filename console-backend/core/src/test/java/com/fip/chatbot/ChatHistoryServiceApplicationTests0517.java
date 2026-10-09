package com.fip.chatbot;

import com.fip.chatbot.common.usercenter.ActionResult;
import com.fip.chatbot.common.usercenter.OaSearchModel;
import com.fip.chatbot.common.usercenter.UserArchive;
import com.fip.chatbot.common.usercenter.UserDirectoryClient;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.action.enums.ChannelWebDisplayEnum;
import com.fip.chatbot.common.constants.QlwConstants;
import com.fip.chatbot.common.constants.RedisConstants;
import com.fip.chatbot.common.redis.RedisCache;
import com.fip.chatbot.common.user.UserService;
import com.fip.chatbot.common.utils.DateTimeUtils;
import com.fip.chatbot.common.utils.qlw.FarmUtils;
import com.fip.chatbot.digital.domain.KnowledgeBaseDTO;
import com.fip.chatbot.digital.domain.MetabaseSkillsParam;
import com.fip.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.fip.chatbot.digital.service.DigitalExpertMindsetService;
import com.fip.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.fip.chatbot.digital.service.DigitalHumanSkillsService;
import com.fip.chatbot.digital.service.MetabaseCategoryService;
import com.fip.chatbot.digital.service.function.FunctionSkillService;
import com.fip.chatbot.digital.vo.CommandParam;
import com.fip.chatbot.llm.domain.AlarmMessageParams;
import com.fip.chatbot.llm.domain.LLMCallback;
import com.fip.chatbot.llm.dto.PigFarmUserInfo;
import com.fip.chatbot.llm.service.AsyncLLMService;
import com.fip.chatbot.llm.service.ChatStageDetailService;
import com.fip.common.constants.Constants;
import com.fip.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.*;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.fip.chatbot.echarts.service.impl.EchartsOptionBuilds.TEMPLATE_ECHARTS;


@SpringBootTest
class ChatHistoryServiceApplicationTests0517 {

    private static Logger logger = LoggerFactory.getLogger(ChatHistoryServiceApplicationTests0517.class);

    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;

    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;

    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;

    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;

    @Resource
    private AsyncLLMService asyncLLMService;

    @Resource
    private RedisCache redisCache;

    @Resource
    private UserDirectoryClient userCenterClient;
    @Resource
    private FunctionSkillService functionSkillService;



    @Test
    public void testOfMetabaseInfo() {
        System.out.println("查询开始");
        JSONArray jsonArray = metabaseCategoryService.selectMetadata("1390,1414,1429,1428,1427,1426,1425,1424,1430,1432,1467,1468,1476,1475");
        for (Object o : jsonArray) {
            JSONObject jsonObject = JSONObject.parseObject(o.toString());
            String json = jsonObject.getString("json");
            JSONObject jsonObject1 = JSONObject.parseObject(json);
            System.out.println("获取itme"+jsonObject1);
        }
        System.out.println("返回的结果是" + jsonArray);
    }

    @Test
    public void testOfMetaData2() {
        System.out.println("测试开始");
        JSONObject mindsetMeta = digitalExpertMindsetService.getExpertMindsetMetaDataCacheListByHumanId(2L);
        System.out.println("测试结束" + mindsetMeta);
    }


    @Test
    public void testOfWorkflowDetail() {
        System.out.println("测试开始");
        JSONArray mindsetMeta = digitalExpertMindsetService.getWorkflowDetailListByHumanId(62L);
        System.out.println("测试结束" + mindsetMeta);
    }


    @Test
    public void testOfSerializable() {
        CommandParam student = new CommandParam();
        student.setDataSize(10);

        try {
            ObjectOutputStream objectOutputStream =
                    new ObjectOutputStream(new FileOutputStream(new File("student.txt")));
            objectOutputStream.writeObject(student);
            objectOutputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        System.out.println("序列化成功！已经生成student.txt文件");
        System.out.println("==============================================");
    }


    @Test
    public void testOfSerializable02() {
        CommandParam student = null;
        try {
            ObjectInputStream objectInputStream =
                    new ObjectInputStream(new FileInputStream(new File("student.txt")));
            student = (CommandParam) objectInputStream.readObject();
            objectInputStream.close();
        } catch (IOException | ClassNotFoundException e) {
            e.printStackTrace();
        }
        System.out.println("反序列化结果为：");
        System.out.println(student);
    }

    @Test
    public void testOfKnowledge() {
        KnowledgeBaseDTO knowledgeCacheInfoByHumanId = digitalHumanKnowledgeService.getKnowledgeCacheInfoByHumanId(2L);
        System.out.println("返回的结果是：" + knowledgeCacheInfoByHumanId);
    }


    @Test
    public void testOfContain() {
        String url = "https://zqlw.nxin.com/disinfection-record?enterpriseId={enterpriseId}&childEnterpriseId={childEnterpriseId}&groupId={groupId}&appid=2006180948090000101&qwer=234132";
        long timeMillis = System.currentTimeMillis();
        for (int i = 0; i < 10000; i++) {
            String substring = url.substring(url.indexOf("?") + 1);
            String[] split = substring.split("&");
            for (String s : split) {
                if (s.contains("appid=")) {
                    String substring1 = s.substring(s.indexOf("appid="));
                    System.out.println("获取的值是" + substring1);
                    break;
                }
            }
        }
        System.out.println("结束" + (System.currentTimeMillis() - timeMillis));
    }

    @Test
    public void testOfContain2() {
        LLMCallback llmCallback = new LLMCallback();
        llmCallback.setFeedback_id("message-round:$0152835189726031:$703,2158460653299560:$1700112373140#db8fb05ef0af49039a3d2b920c86fe3b");
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("name_of_table", "猪只存栏查询数据报表");
        jsonObject.put("link_of_table", " https://report.nxin.com/rpt/AntReport/1347/%E9%9B%86%E5%9B%A2%E5%AD%98%E6%A0%8F%E6%B1%87%E6%80%BB/0?appid=2308291334330000150");
        llmCallback.setTable_links(new JSONArray(jsonObject));
        llmCallback.setType("caption");
        llmCallback.setContent("思考中...(思考中...)");
        System.out.println("参数为：" + llmCallback);
        // 634086739144001641  31315
        JSONObject authorization = new JSONObject();
        authorization.put("userId", 31315);
        authorization.put("enterpriseId", QlwConstants.PERMISSION_DEFAULT_ENTERPRISE_ID);
        redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + llmCallback.getFeedback_id(), authorization, 10, TimeUnit.MINUTES);
        asyncLLMService.sendCallBackToZnt(llmCallback);
        System.out.println("完成========================");
    }

    @Test
    public void test001() {
        String str = "{\"messageSendDescribe\":\"WeChat\",\"hostName\":\"taas-middle-basic03.produce.zs\",\"phoneNumber\":\"15901466306\",\"message\":\"近20分钟taas-middle-finance异常数达到2,内容为：2023-12-14 10:05:46,765 [task-9513] ERROR [taas-middle-finance] com.nxin.middle.finance.channel.service.impl.YeePayChannelServiceImpl (YeePayChannelServiceImpl.java:513) 退款前分账失败, 失败信息：{\\\"code\\\":\\\"OPR21005\\\",\\\"divideRequestId\\\":\\\"JS430102308201707020001\\\",\\\"merchantNo\\\":\\\"10087919292\\\",\\\"message\\\":\\\"分账订单不存在\\\"}.\"}";
        JSONObject jsonObject = JSONObject.parseObject(str);
        System.out.println("结果是：" + jsonObject);
    }

    @Test
    public void test0001() {
        String str = "近20分钟taas-middle-finance异常数达到2,内容为：2023-12-1410:05:46,765[task-9513]ERROR[taas-middle-finance]com.nxin.middle.finance.channel.service.impl.YeePayChannelServiceImpl(YeePayChannelServiceImpl.java:513)退款前分账失败,失败信息：{\"code\":\"OPR21005\",\"divideRequestId\":\"JS430102308201707020001\",\"merchantNo\":\"10087919292\",\"message\":\"分账订单不存在\",\"orderId\":\"430102308161722500001\",\"parentMerchantNo\":\"10087919292\",\"uniqueOrderNo\":\"1013202308160000007412776988\"}.";
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("tem", str);
        System.out.println("结果" + jsonObject);
    }

    @Test
    public void test004() {
        String str = "{\"url\": \"http://dsjapi.i.nxin.com/api/metaBase/68E65772-D6D6-4DEB-A9C1-D08A8656FCFE/data\", \"name\": \"get_anomaly_alert\", \"domain\": \"猪联网\", \"method\": \"post\", \"url_test\": \"http://dsjapi.t.nxin.com/api/metaBase/68E65772-D6D6-4DEB-A9C1-D08A8656FCFE/data\", \"parameters\": {\"in_parameters\": {\"type\": \"11\", \"others\": [{\"name\": \"groupId\", \"type\": \"text\", \"DEFAULT\": \"0\", \"bHeader\": \"0\", \"lm_name\": \"\", \"display_name\": \"集团ID\", \"parameter_id\": \"2341b934-40e6-90ed-6038-6bd671466cf3\", \"lm_description\": \"\"}, {\"name\": \"enterpriseId\", \"type\": \"text\", \"DEFAULT\": \"2404981\", \"bHeader\": \"0\", \"lm_name\": \"\", \"display_name\": \"公司ID\", \"parameter_id\": \"dd34b939-e7ee-f1f6-810d-b6c0032b714e\", \"lm_description\": \"\"}, {\"name\": \"pigfarmid\", \"type\": \"text\", \"DEFAULT\": \"0\", \"bHeader\": \"0\", \"lm_name\": \"\", \"display_name\": \"猪场ID\", \"parameter_id\": \"92422204-c44e-e319-ceb0-f3a29d0692be\", \"lm_description\": \"\"}]}, \"out_parameters\": [{\"mold\": 1, \"name\": \"pigfarm_productprompt_count\", \"sort\": 7, \"type\": 2, \"lm_name\": \"\", \"display_name\": \"猪场生产提示数量(头)\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"enterprisename\", \"sort\": 4, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"公司名称\", \"lm_description\": \"\"}, {\"mold\": 1, \"name\": \"pigfarm_productwarning_count\", \"sort\": 5, \"type\": 2, \"lm_name\": \"\", \"display_name\": \"猪场生产预警数量(头)\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarm_warning_detail\", \"sort\": 6, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场生产预警明细\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarmname\", \"sort\": 2, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场名称\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarm_prompt_detail\", \"sort\": 8, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场生产提示明细\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarmid\", \"sort\": 1, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场ID\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"enterpriseid\", \"sort\": 3, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"公司ID\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarm_productwarning_detail_pignames\", \"sort\": 9, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场生产预警明细耳号详情\", \"lm_description\": \"\"}, {\"mold\": 2, \"name\": \"pigfarm_productprompt_detail_pignames\", \"sort\": 10, \"type\": 1, \"lm_name\": \"\", \"display_name\": \"猪场生产提示明细耳号详情\", \"lm_description\": \"\"}]}, \"description\": \"获取场内生产异常提示\"}";
        JSONObject jsonObject = JSONObject.parseObject(str);
        System.out.println("结果" + jsonObject);
    }

    @Test
    public void test() {
        String dateTimeString = "2023-10-19T06:45:17.000+00:00";
        DateTimeFormatter formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
        LocalDateTime dateTime = LocalDateTime.parse(dateTimeString, formatter);
        // yyyy-MM-dd HH:mm:ss
        Date from = Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant());
        System.out.println(dateTime);
        System.out.println(from);

    }

    @Test
    public void test2() throws ParseException {
        String dateTimeString = "2023-10-19T06:45:17.000+00:00";
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'");
        Date date = format.parse(dateTimeString);
        System.out.println(date);

    }

    @Test
    public void testSql() {
        String str = "[{\"name\":\"dss\",\"type\":\"text\",\"display_name\":\"sss\",\"default\":\"\",\"parameter_id\":\"\",\"lm_name\":\"\",\"bHeader\":\"\",\"lm_description\":\"\"}]";
        Object parse = JSON.parse(str);
        if (parse instanceof JSONObject) {
            JSONObject jsonObject = (JSONObject) parse;
            System.out.println("object");
        } else if (parse instanceof JSONArray) {
            JSONArray jsonArray = (JSONArray) parse;
            System.out.println("arrat");
        }
    }

    @Test
    public void testAlaram(){
        System.out.println("开始");
        AlarmMessageParams alarmMessageParams = new AlarmMessageParams();
        alarmMessageParams.setEnterpriseId("2404981");
        JSONArray jsonArray = metabaseCategoryService.selectFarmAlarm(alarmMessageParams);
        System.out.println("返回的结果是："+jsonArray);
    }
    /**
     * 生成token
     *
     * @return java.lang.String
     * @author Li Lei
     * @since 2021/4/22 9:38
     */
    @Test
    public void token() {

        String token = FarmUtils.getToken("1955730");
        System.out.println("获取结果是："+token);
    }

    @Test
    public void testList(){
        List<PigFarmUserInfo> pigFarmUserInfos = FarmUtils.selectWarnPromptNotifierOfPro("1955730");
        System.out.println("请求结果："+JSONArray.toJSONString(pigFarmUserInfos));
    }
    @Test
    public void testTime(){
             String pigFarmId = "12345";
        try {
            for (int i = 0; i < 10; i++) {
                dayTimesLimitCheck(pigFarmId);
                Thread.sleep(2000);

            }
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        System.out.println("结束");
    }

    private boolean dayTimesLimitCheck(String pigFarmId) {
        if (StringUtils.isBlank(pigFarmId)) {
            return false;
        }
        String cacheKey = RedisConstants.ALARM_DAY_TIMES_LIMIT + pigFarmId;
        Long increment = redisCache.increment(cacheKey);
        System.out.println("获取的次数"+increment);
        if (null == increment) {
            return true;
        }
        if (increment == 1) {
            long tomorrowStartGapSecond = DateTimeUtils.getTomorrowStartGapSecond();
            redisCache.expire(cacheKey, tomorrowStartGapSecond);
        }
        System.out.println("获取过期时间："+redisCache.getExpire(cacheKey));
        if (increment > Integer.parseInt(Constants.ALARM_MESSAGE_DAY_TIMES_LIMIT)) {
            System.out.println("超过次数限制"+increment);
            return false;
        }
        return true;
    }


    /**
     * 通过集团id和企业id查询出计算指标用的猪场id
     */
    @Test
     public void testOfSelectPigFarmId(){
        JSONObject jsonObject = metabaseCategoryService.selectMetricPigFarmInfo(null, "2404981");
        System.out.println("返回的结果是："+jsonObject);
        JSONArray jsonArray = new JSONArray();
    }


    @Test
    public void testDate(){
        System.out.println("开始");
        LocalDate currentDate = LocalDate.now();
        LocalDate previousMonthDate = currentDate.minusMonths(1);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMM");
        String previousMonth = previousMonthDate.format(formatter);
        System.out.println("结果"+previousMonth);
    }


    @Test
    public void testmap(){
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("123","erqwer");
        paramMap.put("314212","erqwer");
        System.out.println("结果是："+paramMap);
        JSONObject resultObj = new JSONObject();
        resultObj.put("name", paramMap);
        System.out.println("获取的结果"+resultObj);
    }



    @Test
    public void testWordsCount(){
        int len1 = getLengthInUtf8Bytes("weeee");
        System.out.println("长度"+len1);
        len1 = getLengthInUtf8Bytes("平均哺乳期(天)");
        System.out.println("长度"+len1);
        len1 = getLengthInUtf8Bytes("数智猪场：9.0");
        System.out.println("长度"+len1);
        len1 = getLengthInUtf8Bytes("数智猪场：109.0");
        System.out.println("长度"+len1);
    }

    private static int getLengthInUtf8Bytes(String input) {
        byte[] bytes;
        try {
            bytes = input.getBytes("UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException("UTF-8 encoding not supported", e);
        }

        return bytes.length;
    }

    @Test
    public void testPlace(){
        // 创建原始JSONObject
        JSONObject originalObject = new JSONObject();
        originalObject.put("key1", "value1");
        originalObject.put("key2", "value2");

        // 使用clone方法复制对象
        JSONObject copiedObject = (JSONObject) originalObject.clone();

        // 修改新对象的内容，不会影响原始对象
        copiedObject.put("key3", "value3");

        // 输出验证
        System.out.println("Original Object: " + originalObject.toString());
        System.out.println("Copied (Cloned) Object: " + copiedObject.toString());


    }
    @Test
    public void testPlaceV2(){
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject("areaRegion");
//        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        optionOrigin.getJSONObject("title").put("text", "更改后");
        JSONObject optionOrigin2 = TEMPLATE_ECHARTS.getJSONObject("areaRegion");
        // 输出验证
        System.out.println("Original Object: " + optionOrigin.toString());
//        System.out.println("Original Objectee: " + option.toString());
        System.out.println("Copied (Cloned) Object: " + optionOrigin2.toString());


    }

    @Test
    void testOfName(){
        OaSearchModel oaSearchModel = new OaSearchModel();
        oaSearchModel.setName("小米米");
        oaSearchModel.setPhone("13512341235");
        oaSearchModel.setSearchNum(1);
        oaSearchModel.setId(1787410L);
        ActionResult<UserArchive> userArchive = userCenterClient.getUserArchive(1787410L);
        String s = "http://files.t.nxin.com/" + userArchive.getData().getImage();
        System.out.println("返回的结果"+JSONObject.toJSONString(userArchive));
        System.out.println("返回的结果"+s);
    }

    @Test
    void testOfAlarm(){
       String options = "";
        JSONObject jsonObject = JSONObject.parseObject(options);
        System.out.println("结果"+jsonObject);


    };

    @Test
    public void testStr(){
       String seriesStr = "{\"name\":\"\",\"type\":\"line\",\"itemStyle\":{\"normal\":{\"color\":\"#6193f9\",\"lineStyle\":{\"color\":\"#6193f9\",\"width\":1},\"areaStyle\":{\"color\":{\"type\":\"linear\",\"x\":0,\"y\":1,\"x2\":0,\"y2\":0,\"colorStops\":[{\"offset\":0,\"color\":\"#fff\"},{\"offset\":1,\"color\":\"#6193f9\"}]}}}},\"data\":[]}";
        JSONObject jsonObject = JSONObject.parseObject(seriesStr);
        System.out.println("结果："+jsonObject);

    }


    @Test
    public void testOfStageList(@Autowired ChatStageDetailService chatStageDetailService){
        LLMCallback llmCallback = new LLMCallback();
        llmCallback.setFeedback_id("message-round:$0152748876508947:$703,2158460653299560:$1735020221476#10f08b7e15e44e0092b508638d345b95");
        llmCallback.setType("reply");
        llmCallback.setContent("测试内容dddd");
        llmCallback.setConversation_id("1018d1ad-0d0e-44f9-a866-4afb3ee8851c");
        chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.ANALYSE.getChannelIndex());
    }


    @Test
    public void  testOfUserInfo(@Autowired UserService userService){
        UserArchive userInfo = userService.getUserInfo(31315);
        System.out.println("结果："+JSONObject.toJSONString(userInfo));
    }

    private String answerOfAlaram = "\n\n<think_deeply>\n\n嗯。现在用户需要分析猪场预警信息，并判断存在异常。首先，我需要获取用户提供猪场的预警数据，找出其中的异常情况。预警信息包括数据预警、设备预警、生物安全预警和生产预警等信息，获取的是是一个json数据。其次，常见的猪场异常包括温度异常、湿度问题、饲料投喂不足、消毒记录缺失、员工操作违规等。每个异常类型需要对应的数据点，比如温度传感器读数、湿度值、饲料量、消毒时间、员工ID和监控记录。\n\n" +
            "接下来，需要分析这些预警数据，识别异常类型。例如，温度过高可能影响猪的健康，湿度不足可能导致环境不适，饲料不足影响生长，消毒缺失增加疾病风险，员工违规操作违反安全规定。根据知识库给出的内容，温度正常范围可能在20-25摄氏度，湿度在60-70%，饲料投喂量根据猪的数量而定。异常情况如高温、低湿度、饲料不足等。员工违规可能涉及未按时消毒、未佩戴防护装备等。\n\n" +
            "然后，需要将异常与具体员工相关联起来。比如消毒记录缺失可能对应负责消毒的员工，监控记录中的未佩戴防护装备对应当班员工。需要确保每个异常都有对应的员工负责，这样才能列出违反规定的员工名单。\n\n" +
            "最后，按照用户之前的格式要求，用文本呈现分析结果，包括异常类型、数值、时间和相关员工。同时保持回答专业，符合农牧业的背景，使用户能够清晰理解问题所在和责任人。需要检查是否有遗漏的异常类型，数据是否全面，以及员工ID和违规行为的对应是否合理。确保数据覆盖多个方面，展示系统的全面分析能力。同时，提醒用户在实际应用中需结合实时情况，并核实具体情况，避免的局限性。\n\n</think_deeply>\n\n " +
            "**以下是信农猪场预警数据与异常事件分析报告** \n" +
            "\n" +
            "**时间范围：2025-05-15 至 2025-05-17**\n" +
            "\n" +
            "\n" +
            "## 一、环境监控异常  \n" +
            "### 1. 温度异常  \n" +
            "- 栋舍A3：5月16日14:25 温度达32℃（标准范围20-25℃）  \n" +
            "- 责任人：刘宗宁，猪场负责人，工号1023  \n" +
            "- 原因：未及时启动降温系统  \n" +
            "\n" +
            "### 2. 湿度超标  \n" +
            "- 分娩舍B2：5月17日09:40 湿度降至45%（标准≥60%）  \n" +
            "- 责任人：刘宗宁，猪场负责人，工号1023  \n" +
            "- 原因：未按规程调节通风设备  \n" +
            "\n" +
            "\n" +
            "## 二、生产操作违规  \n" +
            "### 1. 饲料投喂不足  \n" +
            "- 育肥区C5：5月15日 晚班投喂量仅达标准的78%  \n" +
            "- 违规人员：赵东华，饲养员，工号1013  \n" +
            "- 原因：未执行定量投喂标准  \n" +
            "\n" +
            "### 2. 消毒程序缺失  \n" +
            "- 5月16日 车辆消毒通道无操作记录（应每4小时消毒）  \n" +
            "- 当值人员：李华，司机，工号1023  \n" +
            "- 原因：系统无消毒操作日志  \n" +
            "\n" +
            "\n" +
            "## 三、生物安全风险  \n" +
            "### 1. 防护装备违规  \n" +
            "- 5月17日07:20 监控发现王祖平（技术员，工号1056）进入隔离区未佩戴护目镜  \n" +
            "- 违规证据：视频记录编号VD-20250517-072034    \n" +
            "\n" +
            "### 2. 跨区流动违规  \n" +
            "- 刘鹏（技术员，工号1021）未经过洗消程序直接从屠宰区进入配种舍  \n" +
            "- 发生时间：5月16日16:15  \n" +
            "\n" +
            "\n" +
            "## 四、设备故障响应  \n" +
            "### 1. 报警响应延迟  \n" +
            "- 5月15日22:10 氨气传感器报警后，张霜（技术员，工号1041）延迟38分钟处理  \n" +
            "- 最大浓度值：28ppm（安全阈值≤20ppm）  \n" +
            "\n" +
            "\n" +
            "## 整改建议  \n" +
            "1. 对以上员工进行《GB/T 17824-2025 规模化猪场操作规程》再培训  \n" +
            "2. 已发送违规员工的信息给主管，并通知人力资源部门  \n" +
            "3. 建议安装智能消毒系统（参考：农信互联AIoT消毒监管方案）  \n" +
            "4. 启用生物安全分区分级管理系统（爱思大模型防疫模块可提供支持）  ";
    private String answerOfMAss = "\n\n<think_deeply>\n\n好的。用户需要生成淘汰母猪建议清单。首先，我需要查询当前猪场的母猪数量，日龄，列出表格，输出当前猪场后备批次的信息。然后，需要收集本场历史后备母猪首配日龄和首配体重，以及对应的首胎窝均总仔数、窝均健仔数、窝均产仔窝重，找到最佳的首配日龄和首配体重。之后，根据最佳首配日龄和首配体重，本场的后备培育率，本场后备母猪历史生长曲线，推算当前后备母猪最佳配种入群时间与数量。之后，获取当前猪场的母猪淘汰规则，触发条件的母猪数量50头（当前状态为空怀、哺乳、妊娠天数＞90天的），当前后备母猪可补充数量为39头，当前猪场满产规模为1255，根据满产优先原则，以及历史后备母猪的来源都是采购入场，推断本场无法自留后备，故无法满足淘汰50头母猪的计划，故需要优化淘汰规则，获取本场近6个月分娩母猪胎次与对应窝均产活仔数。\n\n" +
            "基于以上规则，综合推算，将当前淘汰规则中高胎次母猪淘汰的胎次由原来的7胎调整为8胎，可减少母猪淘汰9头，按照优化后的淘汰计划淘汰和更新后，本场规模变为1253，符合满产原则。将新规则下的待淘汰母猪，按照当前状态进行分类：空怀的、哺乳的、妊娠的（＞90天），根据当前状态预估可以淘汰的日期，再当前后备母猪批次的首配日期范围匹配待淘汰母猪的可淘汰日期范围，输出母猪淘汰更新计划表。\n\n" +
            "最后，考虑到用户更方便的理解，需要整理相应表格，某些表格需要通过图表来展现，我将调用图表制作技能，生成相应的图表展现。将生成产仔情况与首配日龄的关系图，产仔情况与首配体重的关系图和窝均产仔数分布图。\n\n</think_deeply>\n\n " +
            "### 1. 首先查询当前猪场的后备母猪数量，当前日龄和当前体重等数据，列出表格。以下为输出的当前猪场后备批次的信息：\n" +
            "  | 批次       | 头数/头 | 当前日龄/日 | 当前体重/kg |\n" +
            "  |---|---|---|---|\n" +
            "  | 后备241005批     | 10      | 230         | 135         |\n" +
            "  | 后备241005批     | 16      | 205         | 121         |\n" +
            "  | 后备241210批     | 20      | 190         | 115         |\n" +
            "\n" +
            "\n" +
            "### 2. 收集本场历史后备母猪首配日龄和首配体重，以及对应的首胎窝均总仔数、窝均健仔数、窝均产仔窝重，找到最佳的首配日龄和首配体重。下图为产仔情况与首配日龄、首配体重的关系图。\n" +
            "![img](https://nfs.nxin.com/nxsj/20250517225203/image_01.png)  \n" +
            "![img](https://nfs.nxin.com/nxsj/20250517225235/iamge02.png)  \n" +
            "\n" +
            "从以上数据和图表中，可以看出最佳首配日龄和首配体重分别是240d±5天，140kg±5公斤。\n" +
            "\n" +
            "\n" +
            "### 3. 根据最佳首配日龄和首配体重，本场的后备培育率，本场后备母猪历史生长曲线，推算当前后备母猪最佳配种入群时间与数量如下：\n" +
            "| 批次       | 首配日期范围       | 可配头数/头 |\n" +
            "|---|---|---|\n" +
            "| 后备241005批     | 25/5/21~25/6/1    | 9           |\n" +
            "| 后备241123批     | 25/6/16~25/6/26   | 14          |\n" +
            "| 后备241210批     | 25/6/28~25/7/8    | 16          |\n" +
            "\n" +
            "\n" +
            "### 4. 获取当前猪场的母猪淘汰规则，触发条件的母猪数量50头（当前状态为空怀、哺乳、妊娠天数＞90天的），当前后备母猪可补充数量为39头，当前猪场满产规模为1255，根据满产优先原则，以及历史后备母猪的来源都是采购入场，推断本场无法自留后备，故无法满足淘汰50头母猪的计划，故需要优化淘汰规则，获取本场近6个月分娩母猪胎次与对应窝均产活仔数如下：\n" +
            "![img](https://nfs.nxin.com/nxsj/20250517225347/image03.png)\n" +
            "\n" +
            "\n" +
            "\n" +
            "综合推算，将当前淘汰规则中高胎次母猪淘汰的胎次由原来的7胎调整为8胎，可减少母猪淘汰9头，按照优化后的淘汰计划淘汰和更新后，本场规模变为1253，符合满产原则。\n" +
            "\n" +
            "### 5. 将新规则下的待淘汰母猪，按照当前状态进行分类：空怀的、哺乳的、妊娠的（＞90天），根据当前状态预估可以淘汰的日期：\n" +
            "| 耳号       | 当前状态       | 淘汰原因                 | 可淘汰日期   |\n" +
            "|---|---|---|---|\n" +
            "| XN1024        | 断奶-9天      | 连续2胎产仔数小于5       | 25/5/16      |\n" +
            "| XN1022        | 流产-3天      | 连续流产2次             | 25/5/16      |\n" +
            "| XN1089        | 哺乳-11天     | 空怀                   | 25/5/26      |\n" +
            "| XN1028        | 哺乳-5天      | 哺乳期                 | 25/6/2       |\n" +
            "| XN1101        | 妊娠-101天    | 妊娠大于90天            | 25/6/21      |\n" +
            "| XN1102        | 妊娠-92天     | 妊娠大于90天            | 25/6/29      |\n" +
            "\n" +
            "\n" +
            "### 6. 根据当前后备母猪批次的首配日期范围匹配待淘汰母猪的可淘汰日期范围，输出母猪淘汰更新计划表。\n" +
            "| 耳号       | 当前状态       | 淘汰原因                 | 可淘汰日期   | 匹配更换的后备母猪批次 |\n" +
            "|---|---|---|---|---|\n" +
            "| XN1089        | 哺乳-11天     | 空怀                       | 25/5/26      | 后备241005批                 |\n" +
            "| XN1028        | 哺乳-5天      | 哺乳期                       | 25/6/2       | 后备241005批                 |\n" +
            "| XN1101        | 妊娠-101天    | 妊娠大于90天                       | 25/6/21      | 后备241005批                 |\n" +
            "| XN1102        | 妊娠-92天     | 妊娠大于90天                       | 25/6/29      | 后备241005批                 |"
    ;
    private String answerOfRecomand = "\n\n<think_deeply>\n\n好的。我现在需要帮助用户分析猪场经营信息，根据用户的个人需求并推荐预混料饲料。首先，用户的猪场经营信息中包括母猪、公猪和后备猪、育肥猪、保育猪等存栏情况，需要查询不同种类猪只的具体信息，先获取实际数据。\n\n" +
            "用户的问题是关于推荐预混料饲料，但可能需要根据多种因素来推荐饲料。包括用户之前的购买记录，常用的饲料品牌和型号等个人便好信息，这些数据需要查询农信商城中的购买记录获取实际数据。同时还需要考虑饲料的价格，运费，供应商的评估情况等等，这些数据需要考虑农信商城上在售的实际商品信息，也需要通过查询获取具体数据。\n\n" +
            " 还要注意用户可能的深层次需求，比如降低成本，提高生长效率货母猪繁殖性能。需要确保推荐不仅基于存栏数量，还要考虑这些因素。此外，是否有特殊健康状况的猪只特别需要关注，比如是否需要添加维生素或矿物质。\n\n" +
            "最后，保持回答结构清晰，分点列出，确保用户容易理解。需要提醒用户根据实际情况进行选择，并通过农信商城可直接购买，并建议与供应商沟通以获得更准确的价格建议。\n\n</think_deeply>\n\n " +
            "### 回复内容：\n" +
            "猪场预混料饲料推荐分析 \n" +
            "\n" +
            "## 一、存栏结构：\n" +
            "- 哺乳仔猪：1200  \n" +
            "- 保育猪：398  \n" +
            "- 育肥猪：2600  \n" +
            "- 母猪：800  \n" +
            "- 公猪：16  \n" +
            "\n" +
            "## 二、预混料推荐逻辑\n" +
            "\n" +
            "### 按生长阶段匹配\n" +
            "\n" +
            "\n" +
            "| 猪群阶段       | 核心营养需求                     | 预混料类型                      |\n" +
            "|----------------|----------------------------------|--------------------------------|\n" +
            "| 哺乳仔猪       | 高消化率、免疫增强               | 乳猪开口料预混料（4%浓度）     |\n" +
            "| 保育猪         | 肠道健康、促生长                 | 保育期专用预混料（5%浓度）     |\n" +
            "| 育肥猪         | 高能量、低成本增重               | 育肥强化型预混料（3%浓度）     |\n" +
            "| 母猪           | 繁殖性能优化（叶酸、生物素）     | 母猪专用预混料（多维+矿物质）  |\n" +
            "| 公猪           | 精子质量提升（锌、硒、维生素E）  | 种公猪专用预混料               |\n" +
            "\n" +
            "### 成本效益分析\n" +
            "- **预算敏感型**：选择基础型预混料（如正大康地CP88系列，性价比高）。  \n" +
            "- **性能优先型**：选择功能型预混料（如安迪苏\"优益多\"，含酶制剂和益生菌）。  \n" +
            "\n" +
            "## 三、具体品牌及型号推荐\n" +
            "\n" +
            "| 猪群阶段 | 推荐品牌   | 型号          | 核心优势                     | 参考价格（元/吨） |\n" +
            "|----------|------------|---------------|------------------------------|------------------|\n" +
            "| 哺乳仔猪 | 双胞胎     | 乳黄金4%      | 乳清粉+酸化剂，减少腹泻      | 12,000           |\n" +
            "| 保育猪   | 大北农     | 宝宝壮5%      | 高蛋白+益生菌，促吸收        | 10,500           |\n" +
            "| 育肥猪   | 新希望六和 | 速肥宝3%      | 能量强化，料肉比降低0.2      | 8,800            |\n" +
            "| 母猪     | 禾丰牧业   | 孕动力多维    | 精准繁殖营养，提高产仔数     | 15,000           |\n" +
            "| 公猪     | 海大集团   | 种公王        | 锌硒配方，提升精子活力       | 16,000           |\n" +
            "\n" +
            "## 四、执行建议\n" +
            "推荐在农信商城购买的预混料饲料列表：  \n" +
            "\n" +
            "1. **GA350蛋鸡复合预混合饲料**（商品ID：230509134479002）  \n" +
            "    \n" +
            "   \n\n<a href=\"https://sc.nxin.com/goods/queryGoodsDetailInfo/230509134479002\" target=\"_blank\" title=\"点击购买\">点击购买</a>\n\n\n" +
            "   ![img](https://nfs.nxin.com/nxsj/20250518000007/goods_01.png)\n\n\n" +
            "   **推荐理由**：适用于蛋鸡养殖，提供全面的营养补充，提高产蛋率。  \n" +
            "   **商品优势**：科学配方，营养均衡，增强鸡只免疫力。  \n" +
            "\n" +
            "2. **5180-8%仔猪复合预混合饲料**（商品ID：240814171278002）  \n" +
            "  <a href=\"https://sc.nxin.com/goods/queryGoodsDetailInfo/240814171278002\" target=\"_blank\" title=\"点击购买\">点击购买</a>\n\n\n" +
            "   ![img](https://nfs.nxin.com/nxsj/20250518000727/goods_02.png)\n\n\n" +
            "   **推荐理由**：专为仔猪设计，促进生长发育，提高成活率。  \n" +
            "   **商品优势**：高营养含量，易消化吸收，增强仔猪体质。  \n" +
            "\n" +
            "3. **4%仔猪复合预混合饲料(H411)-20KG**（商品ID：240821183779002）  \n" +
            "  <a href=\"https://sc.nxin.com/goods/queryGoodsDetailInfo/240821183779002\" target=\"_blank\" title=\"点击购买\">点击购买</a>\n\n\n" +
            "   ![img](https://nfs.nxin.com/nxsj/20250518000822/goods_03.png)\n\n\n" +
            "   **推荐理由**：适合仔猪早期饲养，提供必需的营养成分。  \n" +
            "   **商品优势**：配方科学，促进骨骼发育，提高饲料转化率。  \n" +
            "\n" +
            "4. **海合牌-8%仔猪复合预混合饲料（ZL812）-20KG**（商品ID：230612105479002）  \n" +
            " <a href=\"https://sc.nxin.com/goods/queryGoodsDetailInfo/230612105479002\" target=\"_blank\" title=\"点击购买\">点击购买</a>  \n\n\n" +
            "   ![img](https://nfs.nxin.com/nxsj/20250518000849/goods_04.png)\n\n\n" +
            "   **推荐理由**：专为仔猪设计，促进健康成长，提高抗病力。  \n" +
            "   **商品优势**：营养全面，易消化，提升仔猪生长速度。  \n" +
            "\n" +
            "5. **海合牌-8%中猪复合预混合饲料（ZL813）-20KG**（商品ID：230510155979002）  \n" +
            "   <a href=\"https://sc.nxin.com/goods/queryGoodsDetailInfo/230510155979002\" target=\"_blank\" title=\"点击购买\">点击购买</a>  \n\n\n" +
            "  ![img](https://nfs.nxin.com/nxsj/20250518000921/goods_05.png)\n\n\n" +
            "   **推荐理由**：适合中猪阶段，提供均衡营养，促进肌肉生长。  \n" +
            "   **商品优势**：高蛋白含量，增强免疫力，提高饲料利用率。  \n" +
            "\n" +
            "## 五、总结\n" +
            "依托猪场的自身条件，考虑到商品价格、运费及供应商评价等因素，推荐以上饲料。这些预混料饲料适合规模化、集约化的生猪养殖场，特别是瘦肉型猪只的饲养。它们能够提供全面的营养支持，促进猪只健康生长，提高养殖效率和经济效益。";

    String answerOfChina =
            "\n\n <think_deeply>\n\n"+
                    "- 中国人民共产党万岁\n" +
                    "- 中华人民共和国万岁\n" +
                    "- 中国人民万岁"+
                    "\n\n</think_deeply>\n\n"+

            "# 关于纪念抗战胜利80周年阅兵活动的阐述\n" +
            "\n" +
            "## 活动背景与意义\n" +
            "阅兵是国家礼仪活动的重要组成部分，中国古代就有“沙场秋点兵”的做法。重大纪念日举行阅兵活动是世界许多国家的惯例，是纪念活动不应缺少的一部分。此次阅兵，是纪念中国人民抗日战争暨世界反法西斯战争胜利80周年活动的重要组成部分，主题是**纪念抗战伟大胜利、弘扬抗战伟大精神**。\n" +
            "\n" +
            "## 主要目的\n" +
            "- 彰显中国人民抗日战争作为世界反法西斯战争东方主战场的历史地位和对世界反法西斯战争胜利的重大贡献。\n" +
            "- 彰显中国共产党在抗日战争中的中流砥柱作用。\n" +
            "- 彰显中国坚决捍卫二战胜利成果和国际公平正义、积极推动构建人类命运共同体的责任担当。\n" +
            "- 充分展示人民军队坚定维护核心、坚决听党指挥的政治自觉和实际行动。\n" +
            "- 展示人民军队政治建军新风貌、力量结构新布局、现代化建设新进展、备战打仗新成效。\n" +
            "- 展示坚决维护国家主权、安全、发展利益，坚定不移维护世界和平的决心意志和强大实力。\n" +
            "- 激励全党全军全国各族人民更加紧密地团结在以习近平同志为核心的党中央周围，为如期实现建军一百年奋斗目标、加快把人民军队建成世界一流军队，为以中国式现代化全面推进强国建设、民族复兴伟业而努力奋斗。\n" +
            "\n" +
            "## 核心要点\n" +
            "\n" +
            "### ● 宣示军队听党指挥的坚定信念\n" +
            "这次阅兵是军队政治建军新成效、政治整训新成果的一次集中体现，部队始终保持坚定的政治自觉、饱满的革命热情、昂扬的精神风貌，时刻准备接受党中央、习主席的检阅，始终忠诚核心、拥戴核心、维护核心、捍卫核心，做党和人民可以完全信赖的英雄军队。\n" +
            "\n" +
            "### ● 凸显纪念抗战胜利的鲜明主题\n" +
            "这次阅兵，抽组抗战英雄部队、高擎抗战功勋荣誉旗帜，展示新时代国防和军队建设成就，是为了向世界宣示中国人民铭记历史、珍爱和平，坚决捍卫中国人民抗日战争和世界反法西斯战争胜利成果。\n" +
            "\n" +
            "### ● 展示军兵种结构的崭新布局\n" +
            "这次阅兵，在党旗、国旗、军旗引领下，受阅方队将擎军旗和武警部队旗集中亮相，这是我军力量结构新布局在阅兵中的首次集中展示。\n" +
            "\n" +
            "### ● 体现能打胜仗的实力底气\n" +
            "这次参阅的武器装备，都是从国产现役主战装备中遴选，首次亮相的新型装备占比很大，地面和空中装备都是体系编成、混合编组，部分陆海空基战略重器、高超精打、无人和反无人装备，也是第一次对外展示，充分彰显我军捍卫国家主权、安全、发展利益，以及维护世界和平的强大能力。";
    @Test
    public void testOfActionOfMAss(){
        JSONObject param = new JSONObject();
        param.put("分析猪场预警数据，判断存在哪些异常，给我列出违反规定的员工",answerOfAlaram);
        param.put("分析母猪数据，给我淘汰母猪建议清单",answerOfMAss);
        param.put("分析猪场经营数据，给我推荐一款预混料饲料",answerOfRecomand);
        param.put("九三月饼文永远",answerOfChina);
        String url = "https://chatapi.nxin.com/api/portal/v1/llm/qa/stream/model/cache/add";
        String str =  HttpClientService.doPostJson(url, null, param.toJSONString());
        System.out.println("结果"+ JSONObject.toJSONString(str));


    }


    @Test
    public void testOfFunctionSkill() {
        FunctionSkillMetaInfo functionSkillMetaInfo = functionSkillService.getFunctionSkillMetaInfo(28L, null);
        System.out.println("函数技能元数据" + JSONObject.toJSONString(functionSkillMetaInfo));
    }


    }
