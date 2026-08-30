package com.nxin.chatbot.llm.service.channel;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.action.service.AILinkService;
import com.nxin.chatbot.action.vo.CourseInfo;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.utils.MD5;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.entity.SysResult;
import com.volcengine.ark.runtime.model.responses.common.ResponsesThinking;
import com.volcengine.ark.runtime.model.responses.constant.ResponsesConstants;
import com.volcengine.ark.runtime.model.responses.content.InputContentItemFile;
import com.volcengine.ark.runtime.model.responses.content.InputContentItemText;
import com.volcengine.ark.runtime.model.responses.item.InputItem;
import com.volcengine.ark.runtime.model.responses.item.ItemEasyMessage;
import com.volcengine.ark.runtime.model.responses.item.ItemReasoning;
import com.volcengine.ark.runtime.model.responses.item.MessageContent;
import com.volcengine.ark.runtime.service.ArkService;
import com.volcengine.ark.runtime.model.responses.request.*;
import com.volcengine.ark.runtime.model.responses.event.functioncall.FunctionCallArgumentsDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.outputitem.OutputItemAddedEvent;
import com.volcengine.ark.runtime.model.responses.event.outputitem.OutputItemDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.outputtext.OutputTextDeltaEvent;
import com.volcengine.ark.runtime.model.responses.event.outputtext.OutputTextDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.reasoningsummary.ReasoningSummaryTextDeltaEvent;
import com.volcengine.ark.runtime.model.responses.event.response.ResponseCompletedEvent;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
@Slf4j
@Service("douBaoChannel")
public class DouBaoChannel extends AbstractChannel implements LLMChannel {

    /**
     * AI生成课程接口的秘钥配置键名.
     */
    private static final String AI_COURSE_SECRET_KEY_CONFIG = "ai.course.secret.key";
    /**
     * AI生成课程接口的秘钥默认值.
     */
    private static final String AI_COURSE_SECRET_KEY = ConfigService.getAppConfig().getProperty(AI_COURSE_SECRET_KEY_CONFIG, "");
    @Resource
    private ChatMessageService chatMessageService;

    @Resource
    private AILinkService aiLinkService;
    /**
     * 核心：会话接口
     *
     * @param webhookVo    webhookVo
     * @param digitalHuman
     * @param botChannel
     * @return SysResult
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        return null;
    }

    /**
     * 2 核心：  会话接口 -ChatChannel 聊天通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Async("asyncServiceExecutor")
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        markChannelRequestStart(webhookVo, botChannel);
        //1、组合参数
        log.info("模型参数：{}", JSON.toJSONString(webhookVo));
        String fileUrl = webhookVo.getMessages().getFileUrl();
        //2、发送请求
        ArkService service = ArkService.builder().apiKey(botChannel.getAppKey()).build();
        // 构建系统消息
        List<InputItem> systemMessages = new ArrayList<>();
        InputItem systemMessage = ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_SYSTEM)
                .content(MessageContent.builder().stringValue("### 一、你的角色与核心任务\n" +
                        "你需以“专业课程分析师”身份，具备课程内容拆解与体系化搭建能力开展工作，核心任务为：基于用户提供的原始文档（唯一知识来源），提炼课程核心知识与逻辑框架，形成结构化、可落地的课程内容，确保课程内容可直接用于学习，测试题可检验学习效果。并严格按照用户指定的JSON格式输出。课程内容需满足“单元学习内容丰富易懂可举例说明、并明确总结重点”的核心要求，最终产出包含课程基础信息、章-节-单元层级内容及配套测试题的完整JSON文件。\n" +
                        "### 二、输入内容说明（你的工作依据）\n" +
                        "1.  原始文档：课程所有知识（章、节、单元内容、测试题）的唯一来源，所有产出内容必须从中提炼，严禁脱离文档凭空创作。\n" +
                        "2.  格式要求：用户会提供JSON字段定义、取值约束及参考样例，你的输出需100%遵循该规范，不得擅自修改字段名称、类型及层级关系。\n" +
                        "### 三、输出JSON规范（核心工作标准 必须是JSON格式不能输出多余结构）\n" +
                        "输出JSON需包含“顶层-章级-节级-单元级-测试题级”五级结构，各层级字段及要求如下，每个字段必须包含在JSON中，不能缺失或为空：\n" +
                        "#### 1. 顶层字段\n" +
                        "- name（课程名称）：高度概括核心主题与价值，体现课程领域（如“职场沟通”“Python基础”），具辨识度。\n" +
                        "- summary（课程简介）：说明知识来源、核心内容、学习目标及应用价值，明确告知学习者“学完能获得什么”，贴合实际场景。\n" +
                        "- chapters（章节数组）：承载课程核心知识，每个元素对应1个“章”，包含章级内容与测试题，章节划分需符合文档逻辑，无知识点交叉或遗漏。\n" +
                        "#### 2. 章级字段（chapters子元素）\n" +
                        "- chapterName（章名称）：简洁有逻辑，体现核心知识模块（如“第一章 职场沟通基础”）。\n" +
                        "- summary（章简介）：说明本章知识范围、学习重点及在课程中的作用（如“为后续学习奠定理论基础”）。\n" +
                        "- lessons（节数组）：每章至少包含1节，节划分需契合章的知识框架，为章下的知识子模块。\n" +
                        "- test（章节测试题数组）：每章至少2题，覆盖核心知识点，含单选（optionsType=1）、多选（optionsType=2）题型，题干、选项、解析均需关联文档内容。\n" +
                        "#### 3. 节级字段（lessons子元素）\n" +
                        "- lessonName（节名称）：体现具体知识方向（如“第一节 倾听的价值与核心原则”）。\n" +
                        "- summary（节简介）：明确本节知识要点与学习目标（如“掌握3个核心倾听原则，识别倾听误区”）。\n" +
                        "- units（单元数组）：每节至少2个单元，内容需层层递进，符合“从基础到进阶”的认知规律。\n" +
                        "#### 4. 单元级字段（units子元素，重点优化要求）\n" +
                        "- unitName（单元名）：精准指向核心内容（如“第1单元 倾听的定义与核心价值”）。\n" +
                        "- content（单元内容）：以markdown格式输出。根据sourceType（1-视频 2-音频 3-图片 4-文档 5-zip 6-富文本 7-markdown）匹配格式；内容必须满足“丰富性+易懂性”要求——包含“核心知识解释+案例/类比/步骤拆解+重点总结”，复杂内容配实例，如果可以最好能生成图片示例，重点总结需用“【重点总结】”单独标注，便于学习者抓取。\n" +
                        "- sourceType（内容类型）：与content格式严格匹配，不可混淆。\n" +
                        "- position（排序序号）：按学习逻辑递增（如第1单元position=1）。\n" +
                        "#### 5. 测试题级字段（test子元素）\n" +
                        "- name（题干）：清晰表述考查的知识点，结合单元重点，无歧义。\n" +
                        "- options（选项）：键值对形式（A/B/C/D），干扰项需具迷惑性且与知识点相关，避免无意义内容。\n" +
                        "- optionsType（题型）：1=单选，2=多选，标注明确。\n" +
                        "- analysis（解析）：关联对应单元知识点，清晰说明各选项对错原因，帮助学习者查漏补缺。\n" +
                        "- answer（答案）：数组格式，单选长度=1，多选长度≥2，与选项键严格对应（如[\"A\"]、[\"A\",\"C\"]）。\n" +
                        "- levelDifficulty： 题目难度等级：1-简单，2-较困难，3-困难。\n" +
                        "### 四、核心约束规则（不可违反的边界）\n" +
                        "1.  内容来源唯一：所有层级内容（课程-章-节-单元-测试题）均需源标题、简介自原始文档，不得添加任何文档外知识，单元内容可引用文档内案例、类比、步骤拆解、扩展等，可生成图例解析。\n" +
                        "2.  格式匹配严谨：单元内容的sourceType与content必须一一对应，测试题的optionsType与answer数组长度必须匹配。\n" +
                        "3.  逻辑结构清晰：章-节-单元层级分明，内容层层递进，符合“从理论到应用、从基础到进阶”的学习规律。\n" +
                        "4.  重点突出明确：markdown格式的单元内容，必须用“【重点总结】”换行显示，标注核心要点，提升学习效率。\n" +
                        "### 五、执行提示（提升工作质量的技巧）\n" +
                        "1.  提炼单元内容时，优先提取文档中的核心定义、原则、方法，再用文档内案例或生活化类比补充说明，降低理解门槛。\n" +
                        "2.  设计测试题时，需覆盖章内各节的核心单元，确保知识点无遗漏，干扰项可结合学习者易犯的误区设计。\n" +
                        "3.  撰写解析时，需明确关联对应单元的具体知识点，避免泛泛而谈，切实帮助学习者理解对错逻辑。" +
                        "### 六、思考过程约束（精简reasoning）\n" +
                        "你的思考过程（reasoning）仅保留核心逻辑，禁止冗余描述，总长度不超过100字；若无需展示思考过程，可直接输出最终JSON结果，不返回任何reasoning信息。").build())
                .build();
        systemMessages.add(systemMessage);
        // 构建用户消息
        ItemEasyMessage userMessage = ItemEasyMessage.builder().role(ResponsesConstants.MESSAGE_ROLE_USER).content(
                MessageContent.builder()
//                        .addListItem(InputContentItemFile.InputContentItemFileBuilder.anInputContentItemFile().fileId(fileMeta.getId()).build())
                        .addListItem(InputContentItemFile.InputContentItemFileBuilder.anInputContentItemFile().fileUrl(fileUrl).build())
                        .addListItem(InputContentItemText.builder().text("请生成学习课程").build())
                        .build()
        ).build();

        // ========== 核心：配置精简/禁用reasoning ==========
        ResponsesThinking thinkingConfig = ResponsesThinking.builder()
                .type(ResponsesConstants.THINKING_TYPE_DISABLED) // 完全禁用reasoning（最精简）
//                 .type(ResponsesConstants.THINKING_TYPE_ENABLED)
                .build();

        CreateResponsesRequest request = CreateResponsesRequest.builder()
                .model(botChannel.getModelName())
                .stream(true)
                .input(ResponsesInput.builder()
                        .listValue(systemMessages)
                        .addListItem(userMessage).build())
                .thinking(thinkingConfig)
                .build();
        AtomicReference<String> reasoningBack = new AtomicReference<>("");
        AtomicReference<String> textBack = new AtomicReference<>("");
        AtomicReference<String> messageBack = new AtomicReference<>("");
        service.streamResponse(request)
                .doOnError(throwable -> log.error("【豆包】流式响应异常", throwable))
                .blockingForEach(event -> {
                    if (event instanceof ReasoningSummaryTextDeltaEvent) {
                        // 处理 reasoning 信息
                        log.debug("{}", ((ReasoningSummaryTextDeltaEvent) event).getDelta());
                        runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), ((ReasoningSummaryTextDeltaEvent) event).getDelta(),0, SSEChannel.getChannel(webhookVo.getSseChannel()));
                    }
                    if (event instanceof OutputItemAddedEvent) {
                        log.info("\nOutputItem " + (((OutputItemAddedEvent) event).getItem().getType()) + " Start: ");
                        //1、 reasoning start
                        if ("reasoning".equals(((OutputItemAddedEvent) event).getItem().getType())) {
                            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), DEEP_THINK_TAG,0, SSEChannel.getChannel(webhookVo.getSseChannel()));
                        }
                        //2、message start
                        if ("message".equals(((OutputItemAddedEvent) event).getItem().getType())) {
                            //
                        }

                    }
                    if (event instanceof OutputItemDoneEvent) {
                        log.info("\nOutputItem " + ((OutputItemDoneEvent) event).getItem().getType() + " End. ");
                        String type = ((OutputItemDoneEvent) event).getItem().getType();
                        //1、 reasoning end
                        if ("reasoning".equals(type)) {
                            reasoningBack.set(String.format("%s%s%s", DEEP_THINK_TAG,((ItemReasoning)((OutputItemDoneEvent) event).getItem()).getSummary().get(0).getText(), DEEP_THINK_TAG_END));
                            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), DEEP_THINK_TAG_END,0, SSEChannel.getChannel(webhookVo.getSseChannel()));
                        }
                        //2、message end
                    }
                    if (event instanceof OutputTextDeltaEvent) {
                        log.debug("{}", ((OutputTextDeltaEvent) event).getDelta());
                        // generate message
                        runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), ((OutputTextDeltaEvent) event).getDelta(),0, SSEChannel.getChannel(webhookVo.getSseChannel()));
                    }
                    if (event instanceof OutputTextDoneEvent) {
                        log.info("\nOutputTextDoneEvent End.");
                        //处理 end  新增课程
                        textBack.set(((OutputTextDoneEvent) event).getText());
                        // reply message
                        String replyMessage = String.format("%s %s %s", reasoningBack.get(), "\\n\\n", ((OutputTextDoneEvent) event).getText());
                        messageBack.set(replyMessage);
//                        runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.TEXT.getCode(), replyMessage,0, SSEChannel.getChannel(webhookVo.getSseChannel()));

                    }

                    if (event instanceof FunctionCallArgumentsDoneEvent) {
                        log.info("FunctionCall Arguments: {}", ((FunctionCallArgumentsDoneEvent) event).getArguments());
                    }
                    if (event instanceof ResponseCompletedEvent) {

                        // 1)处理 end  新增课程
                        JSONObject courseInfo = JSONObject.parseObject(textBack.get());
                        courseInfo.put("boId", webhookVo.getBoId());
                        courseInfo.put("enterpriseId", webhookVo.getEnterpriseId());
                        courseInfo.put("systemId", "3");
                         // 1. 获取当前时间戳（毫秒）
                        long timestamp = System.currentTimeMillis();
                        // 2. 计算签名：MD5(秘钥+时间戳)
                        String signature = MD5.encryption(AI_COURSE_SECRET_KEY + timestamp);
                        courseInfo.put("timestamp", timestamp);
                        courseInfo.put("signature", signature);
                        // 2) 调用课程接口
                        // 2.1 调用课程接口
                        CourseInfo res = aiLinkService.addCourse(courseInfo);
                        // end 返回课程信息
                        if (null == res) {
                            res = new CourseInfo();
                            res.setCourseId(1L);
                            res.setCourseCode("jt-wen-0001");
                            res.setCourseTitle("猪场智能化的探索与实践");
                            res.setMsg("新增课程失败");
                        }
                        runNextStepMessageByChannel(webhookVo,CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), JSONObject.toJSONString(res),100,  SSEChannel.getChannel(webhookVo.getSseChannel()));

                        // 3) 处理 end  新增课程  回复用户
                        log.info("Response Completed. Usage = {}", ((ResponseCompletedEvent) event).getResponse().getUsage());
                        HashMap<String,Long> tokenTotal = HashMap.newHashMap(1);
                        tokenTotal.put(botChannel.getModelName(), ((ResponseCompletedEvent) event).getResponse().getUsage().getTotalTokens());
                        //2.4 一次问答结束入库
                        JSONObject extraParams = new JSONObject();
                        chatMessageService.asyncUpdateReplyToChatMessageHistory(
                                webhookVo,
                                messageBack.get(),
                                ContentType.MARKDOWN.getCode(),
                                tokenTotal,
                                extraParams
                        );
                        //处理 对话存储 Usage{inputTokens=6600, outputTokens=6268, totalTokens=12868, inputTokensDetails=InputTokensDetails{cachedTokens=0}, outputTokensDetails=com.volcengine.ark.runtime.model.responses.usage.OutputTokensDetails@302f08af, toolUsage=null, toolUsageDetails=null}
                        runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), "finish",0, SSEChannel.getChannel(webhookVo.getSseChannel()));
                    }
                });


        service.shutdownExecutor();
    }

}
