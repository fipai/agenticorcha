package com.nxin.chatbot.digital.enums;

import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * 知识库知识类型
 * 1:xls 2: 3:csv
 */
public enum KnowledgeBaseFormType {
    xls(1, "xls"),
    xlsx(2, "xlsx"),
    csv(3, "csv"),
    doc(4, "doc"),
    docx(5, "docx"),
    pdf(6, "pdf"),
    txt(7, "txt"),
    md(8, "md"),
    json(9, "json"),
    html(10, "html")
    ;

    private final int type;
    private final String name;


    KnowledgeBaseFormType(int type, String name) {
        this.type = type;
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public int getType() {
        return type;
    }

    /**
     * 通过name获取type类型
     * @param name
     * @return
     */
    public static Integer selectTypeByName(String name){
        if (StringUtils.isBlank(name)){
            return null;
        }
        for (KnowledgeBaseFormType value : KnowledgeBaseFormType.values()) {
            if (value.getName().trim().toLowerCase(Locale.ROOT).equals(name)){
                return  value.getType();
            }
        }
        return null;
    }

}

