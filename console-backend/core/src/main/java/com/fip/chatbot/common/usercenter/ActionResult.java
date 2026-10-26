package com.fip.chatbot.common.usercenter;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActionResult<T> {
    private T data;
    private String error;

    public ActionResult(T data) { this.data = data; }
}
