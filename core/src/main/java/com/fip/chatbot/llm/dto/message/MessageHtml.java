package com.nxin.chatbot.llm.dto.message;

import jakarta.xml.bind.annotation.XmlType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;


@XmlType(propOrder = {"title", "imgurl", "content", "url"})
@Data
@AllArgsConstructor
@NoArgsConstructor
public class MessageHtml {

    /**
     * 标题
     */
    private String title;
    /**
     *
     */
    private String imgurl;
    /*
     * html格式请求(注意:在html格式下如果需要换行需要在标签后加上'\n'符号)
     * */
    private String content;

    private String url;

    public MessageHtml(String title, String content) {
        this.title = title;
        this.content = content;
    }
}
