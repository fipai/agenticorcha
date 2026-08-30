package com.nxin.chatbot.llm.domain;

import java.io.Serial;
import java.io.Serializable;

/**
 * 分析通道返回结果
 *
 * @author slj
 * @date 2023/08/25 11:34
 **/
public class AnalyticResult implements Serializable {
    @Serial
    private static final long serialVersionUID = 7266258805615946150L;
    private int error_code;
    private String info;
    private String result;
    public void setError_code(int error_code) {
        this.error_code = error_code;
    }
    public int getError_code() {
        return error_code;
    }

    public void setInfo(String info) {
        this.info = info;
    }
    public String getInfo() {
        return info;
    }

    public void setResult(String result) {
        this.result = result;
    }
    public String getResult() {
        return result;
    }
}
