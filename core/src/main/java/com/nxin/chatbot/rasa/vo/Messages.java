package com.nxin.chatbot.rasa.vo;

import lombok.Data;

/**
 * 消息体
 *
 * @author slj
 * @date 2023/07/24 16:07
 **/
@Data
public class Messages {
    private String title;
    /**
     * 可选：文件字节 Base64（亦支持 data:*;base64,* 格式）；或与 fileUrl 二选一。
     * OpenClaw {@code input_file} 使用：需配合允许的 MIME（见 chatbot OpenClaw 设计文档）；超长需前端控制（例如 PDF ≤5MB）。
     */
    private String payload;
    /**
     * 附件直链，需可被 OpenClaw 访问（通常为 https）。用于 {@code input_image} 或 {@code input_file} 的 URL 源。
     */
    private String fileUrl;
    /**
     * 业务侧类型提示：image、pdf、docx、pptx、txt、md、json、csv、html 等（大小写不敏感）。
     * OpenClaw 仅对部分格式提供原生输入：图片类 → input_image；pdf/文本类 → input_file；docx/pptx 需转换或仅传文案。
     */
    private String fileType;
    /** 原始文件名，便于 input_file 的 filename 与 MIME 推断 */
    private String fileName;
}
