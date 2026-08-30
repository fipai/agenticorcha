package com.nxin.chatbot.doubao;

import com.volcengine.ark.runtime.model.files.FileMeta;
import com.volcengine.ark.runtime.model.files.UploadFileRequest;
import com.volcengine.ark.runtime.model.responses.common.ResponsesCaching;
import com.volcengine.ark.runtime.model.responses.common.ResponsesThinking;
import com.volcengine.ark.runtime.model.responses.constant.ResponsesConstants;
import com.volcengine.ark.runtime.model.responses.content.InputContentItemFile;
import com.volcengine.ark.runtime.model.responses.content.InputContentItemText;
import com.volcengine.ark.runtime.model.responses.event.functioncall.FunctionCallArgumentsDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.outputitem.OutputItemAddedEvent;
import com.volcengine.ark.runtime.model.responses.event.outputitem.OutputItemDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.outputtext.OutputTextDeltaEvent;
import com.volcengine.ark.runtime.model.responses.event.outputtext.OutputTextDoneEvent;
import com.volcengine.ark.runtime.model.responses.event.reasoningsummary.ReasoningSummaryTextDeltaEvent;
import com.volcengine.ark.runtime.model.responses.event.response.ResponseCompletedEvent;
import com.volcengine.ark.runtime.model.responses.item.InputItem;
import com.volcengine.ark.runtime.model.responses.item.ItemEasyMessage;
import com.volcengine.ark.runtime.model.responses.item.MessageContent;
import com.volcengine.ark.runtime.model.responses.request.CreateResponsesRequest;
import com.volcengine.ark.runtime.model.responses.request.ResponsesInput;
import com.volcengine.ark.runtime.model.responses.response.ResponseObject;
import com.volcengine.ark.runtime.service.ArkService;
import org.junit.jupiter.api.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;


public class TestDouBaoChannel {

    @Test
    public void testDouBaoChannel() {
        String apiKey = "8886efcd-932a-49f4-9076-6523def93156";
        ArkService service = ArkService.builder().apiKey(apiKey).build();
        System.out.println("===== Upload File Example=====");
        // upload a file for responses //                        file(new File("E:\\workspringboot\\agenticorcha-console-service\\doc\\2025.10.24 言和述_20251102111055.pdf")) // replace with your file file path
        FileMeta fileMeta;
        fileMeta = service.uploadFile(
                UploadFileRequest.builder().
                        file(new File("E:\\workspringboot\\agenticorcha-console-service\\doc\\AI云盒实施教程.pdf"))
                        .purpose("user_data")
                        .build());
        System.out.println("Uploaded file Meta: " + fileMeta);
        System.out.println("status:" + fileMeta.getStatus());

        try {
            while (fileMeta.getStatus().equals("processing")) {
                System.out.println("Waiting for file to be processed...");
                TimeUnit.SECONDS.sleep(2);
                fileMeta = service.retrieveFile(fileMeta.getId());
            }
        } catch (Exception e) {
            System.err.println("get file status error：" + e.getMessage());
        }
        System.out.println("Uploaded file Meta: " + fileMeta);
        // 构建系统消息
        List<InputItem> systemMessages = new ArrayList<>();
        InputItem systemMessage = ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_SYSTEM)
                .content(MessageContent.builder().stringValue("### 一、你的角色与核心任务\n" +
                        "你需以“专业课程分析师”身份，具备课程内容拆解与体系化搭建能力开展工作，核心任务为：基于用户提供的原始文档（唯一知识来源），提炼课程核心知识与逻辑框架，形成结构化、可落地的课程内容，确保课程内容可直接用于学习，测试题可检验学习效果。并严格按照用户指定的JSON格式输出。课程内容需满足“单元学习内容丰富易懂可举例说明、并明确总结重点”的核心要求，最终产出包含课程基础信息、章-节-单元层级内容及配套测试题的完整JSON文件。\n" +
                        "### 二、输入内容说明（你的工作依据）\n" +
                        "1.  原始文档：课程所有知识（章、节、单元内容、测试题）的唯一来源，所有产出内容必须从中提炼，严禁脱离文档凭空创作。\n" +
                        "2.  格式要求：用户会提供JSON字段定义、取值约束及参考样例，你的输出需100%遵循该规范，不得擅自修改字段名称、类型及层级关系。\n" +
                        "### 三、输出JSON规范（核心工作标准）\n" +
                        "输出JSON需包含“顶层-章级-节级-单元级-测试题级”五级结构，各层级字段及要求如下：\n" +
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
                        "- content（单元内容）：根据sourceType（0=markdown、1=视频地址、2=pdf地址）匹配格式；若为markdown，必须满足“丰富性+易懂性”要求——包含“核心知识解释+案例/类比/步骤拆解+重点总结”，复杂内容配实例，如果可以最好能生成图片示例，重点总结需用“【重点总结】”单独标注，便于学习者抓取。\n" +
                        "- sourceType（内容类型）：与content格式严格匹配，不可混淆。\n" +
                        "- position（排序序号）：按学习逻辑递增（如第1单元position=1）。\n" +
                        "#### 5. 测试题级字段（test子元素）\n" +
                        "- name（题干）：清晰表述考查的知识点，结合单元重点，无歧义。\n" +
                        "- options（选项）：键值对形式（A/B/C/D），干扰项需具迷惑性且与知识点相关，避免无意义内容。\n" +
                        "- optionsType（题型）：1=单选，2=多选，标注明确。\n" +
                        "- analysis（解析）：关联对应单元知识点，清晰说明各选项对错原因，帮助学习者查漏补缺。\n" +
                        "- answer（答案）：数组格式，单选长度=1，多选长度≥2，与选项键严格对应（如[\"A\"]、[\"A\",\"C\"]）。\n" +
                        "- level_difficulty： 题目难度等级：1-简单，2-较困难，3-困难。\n" +
                        "### 四、核心约束规则（不可违反的边界）\n" +
                        "1.  内容来源唯一：所有层级内容（课程-章-节-单元-测试题）均需源标题、简介自原始文档，不得添加任何文档外知识，单元内容可引用文档内案例、类比、步骤拆解、扩展等，可生成图例解析。\n" +
                        "2.  格式匹配严谨：单元内容的sourceType与content必须一一对应，测试题的optionsType与answer数组长度必须匹配。\n" +
                        "3.  逻辑结构清晰：章-节-单元层级分明，内容层层递进，符合“从理论到应用、从基础到进阶”的学习规律。\n" +
                        "4.  重点突出明确：markdown格式的单元内容，必须用“【重点总结】”换行显示，标注核心要点，提升学习效率。\n" +
                        "### 五、执行提示（提升工作质量的技巧）\n" +
                        "1.  提炼单元内容时，优先提取文档中的核心定义、原则、方法，再用文档内案例或生活化类比补充说明，降低理解门槛。\n" +
                        "2.  设计测试题时，需覆盖章内各节的核心单元，确保知识点无遗漏，干扰项可结合学习者易犯的误区设计。\n" +
                        "3.  撰写解析时，需明确关联对应单元的具体知识点，避免泛泛而谈，切实帮助学习者理解对错逻辑。").build())
                .build();
        systemMessages.add(systemMessage);
        // 构建用户消息
        ItemEasyMessage userMessage = ItemEasyMessage.builder().role(ResponsesConstants.MESSAGE_ROLE_USER).content(
                MessageContent.builder()
                        .addListItem(InputContentItemFile.InputContentItemFileBuilder.anInputContentItemFile().fileId(fileMeta.getId()).build())
                        .addListItem(InputContentItemText.builder().text("请生成学习课程").build())
                        .build()
        ).build();

        CreateResponsesRequest request = CreateResponsesRequest.builder()
                .model("ep-20251203134916-2stkd")
                .stream(true)
                .input(ResponsesInput.builder()
                        .listValue(systemMessages)
                        .addListItem(userMessage).build())
                .build();

        service.streamResponse(request)
                .doOnError(Throwable::printStackTrace)
                .blockingForEach(event -> {
                    if (event instanceof ReasoningSummaryTextDeltaEvent) {
                        System.out.print(((ReasoningSummaryTextDeltaEvent) event).getDelta());
                    }
                    if (event instanceof OutputItemAddedEvent) {
                        System.out.println("\nOutputItem " + (((OutputItemAddedEvent) event).getItem().getType()) + " Start: ");
                    }
                    if (event instanceof OutputTextDeltaEvent) {
                        System.out.print(((OutputTextDeltaEvent) event).getDelta());
                    }
                    if (event instanceof OutputTextDoneEvent) {
                        System.out.println("\nOutputText End.");
                    }
                    if (event instanceof OutputItemDoneEvent) {
                        System.out.println("\nOutputItem " + ((OutputItemDoneEvent) event).getItem().getType() + " End.");
                    }
                    if (event instanceof FunctionCallArgumentsDoneEvent) {
                        System.out.println("\nFunctionCall Arguments: " + ((FunctionCallArgumentsDoneEvent) event).getArguments());
                    }
                    if (event instanceof ResponseCompletedEvent) {
                        System.out.println("\nResponse Completed. Usage = " + ((ResponseCompletedEvent) event).getResponse().getUsage());
                    }
                });


        service.shutdownExecutor();
    }

    @Test
    public void tes2() {
        String apiKey = System.getenv("8886efcd-932a-49f4-9076-6523def93156");
        // The base URL for model invocation
        ArkService arkService = ArkService.builder().apiKey(apiKey).baseUrl("https://ark.cn-beijing.volces.com/api/v3").build();

        // 构建系统提示消息
        InputItem systemMessage = ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_SYSTEM)
                .content(MessageContent.builder().stringValue("").build())
                .build();

        List<InputItem> systemMessages = new ArrayList<>();
        systemMessages.add(systemMessage);

        // 构建用户消息
        ItemEasyMessage userMessage = ItemEasyMessage.builder()
                .role(ResponsesConstants.MESSAGE_ROLE_USER)
                .content(MessageContent.builder().stringValue("请生成学习课程").build())
                .build();

        CreateResponsesRequest request = CreateResponsesRequest.builder()
                .model("ep-20250611162607-8bk8c")
                .input(ResponsesInput.builder()
                        .listValue(systemMessages)
                        .addListItem(userMessage)
                        .build())
                .caching(ResponsesCaching.builder().type("enabled").prefix(true).build())
                .thinking(ResponsesThinking.builder().type(ResponsesConstants.THINKING_TYPE_DISABLED).build())
                .build();
        ResponseObject resp = arkService.createResponse(request);
        System.out.println(resp);
        System.out.println("---------------------");
        CreateResponsesRequest request2 = CreateResponsesRequest.builder()
                .model("doubao-seed-1-6-251015")
                .previousResponseId(resp.getId())
                .input(ResponsesInput.builder().addListItem(
                        ItemEasyMessage.builder().role(ResponsesConstants.MESSAGE_ROLE_USER).content(
                                MessageContent.builder().stringValue("人之初").build()
                        ).build()
                ).build())
                .thinking(ResponsesThinking.builder().type(ResponsesConstants.THINKING_TYPE_DISABLED).build())
                .build();
        ResponseObject resp2 = arkService.createResponse(request2);
        System.out.println(resp2);
        System.out.println("---------------------");
        CreateResponsesRequest request3 = CreateResponsesRequest.builder()
                .model("doubao-seed-1-6-251015")
                .previousResponseId(resp.getId())
                .input(ResponsesInput.builder().addListItem(
                        ItemEasyMessage.builder().role(ResponsesConstants.MESSAGE_ROLE_USER).content(
                                MessageContent.builder().stringValue("玉不琢").build()
                        ).build()
                ).build())
                .thinking(ResponsesThinking.builder().type(ResponsesConstants.THINKING_TYPE_DISABLED).build())
                .build();
        ResponseObject resp3 = arkService.createResponse(request3);
        System.out.println(resp3);

        arkService.shutdownExecutor();
    }
}
