package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 大模型回复结果
 *
 * @author slj
 * @date 2023/08/25 13:59
 **/
@Data
public class AnswerResult implements Serializable {

    @Serial
    private static final long serialVersionUID = -4749850143645421888L;

    /**
     * {
     * 	"model": "chatglm2-6b",
     * 	"object": "chat.completion",
     * 	"choices": [{
     * 		"index": 0,
     * 		"message": {
     * 			"role": "assistant",
     * 			"content": "很抱歉，作为人工智能助手，我无法直接查询您的考勤数据。考勤数据通常是由您的雇主或HR部门管理的，您可以尝试联系您的雇主或HR部门，以获取您的考勤数据。如果您需要查询您的考勤数据，请提供您的雇主或HR部门的具体联系信息，我将尽力帮助您。"
     *                },
     * 		"finish_reason": "stop"* 	}],
     * 	"created": 1692972177
     * }
     *
     * {
     * 	"model": "chatllama2-6b",
     * 	"object": "chat.completion",
     * 	"choices": [{
     * 		"index": 0,
     * 		"message": {
     * 			"role": "assistant",
     * 			"content": "很抱歉，作为人工智能助手，我无法直接访问或查看您的考勤数据。考勤数据通常是由您的雇主或雇主授权的第三方公司进行管理和跟踪的。您可以咨询您的雇主或同事，以获取有关考勤数据的更多信息。"
     *                },
     * 		"finish_reason": "stop"* 	}],
     * 	"created": 1693989617
     * }
     */


    private String model;
    private String object;
    private List<ChoicesVo> choices;
    private Long created;

}
