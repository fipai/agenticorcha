package com.nxin.chatbot.digital.domain.param;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 盐城备案对话入参：仅用户问题，其余由服务端预置。
 */
@Data
public class FilingChatParam {

    @NotBlank(message = "问题不能为空")
    private String question;
}
