package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * choices 参数
 *
 * @author slj
 * @date 2023/08/25 14:01
 **/
@Data
public class ChoicesVo implements Serializable {
    @Serial
    private static final long serialVersionUID = 3789517704625386100L;
    /**
     * {
     * 	"model": "chatglm2-6b",
     * 	"object": "chat.completion",
     * 	"choices": [{
     * 		"index": 0,
     * 		"message": {
     * 			"role": "assistant",
     * 			"content": "中国台湾省,简称“台”,是中华人民共和国省级行政区,省会台北,位于中国大陆东南沿海的大陆架上,东临太平洋,西隔台湾海峡与福建省相望;北濒东海,南界巴士海峡与菲律宾群岛相对。"
     *                },
     * 		"finish_reason": "stop"* 	}],
     * 	"created": 1692974477
     * }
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
    
    private Integer index;
    private UserChats message;
    private String finish_reason;
    
}
