package com.nxin.chatbot.openplat.vo;

import com.nxin.common.constants.Constants;

import java.io.Serializable;

/**
 * 开发平台公共返回封装
 *
 * @author slj
 * @date 2023/06/06 17:04
 **/
public class OpenPlatResult<T> implements Serializable {

    private static final long serialVersionUID = -7186739916744467345L;

    /**
     * 响应业务状态
     * 0	成功
     * -1	错误
     */
    private Integer code;
    /**
     * 响应消息
     */
    private String message;
    /**
     * 响应中的数据
     */
    private T data;

    private OpenPlatResult() {
    }

    private OpenPlatResult(T data) {
        this.code = Constants.SUCCESS;
        this.message = Constants.SUCCESS_MSG;
        this.data = data;
    }

    private OpenPlatResult(String message) {
        this.code = Constants.FAIL;
        this.message = message;
    }

    private OpenPlatResult(Integer code, String message) {
        this.code = code;
        this.message = message;
    }

    private OpenPlatResult(Integer code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static OpenPlatResult success() {
        return new OpenPlatResult(Constants.SUCCESS, Constants.SUCCESS_MSG);
    }

    public static OpenPlatResult success(String message) {
        return new OpenPlatResult(Constants.SUCCESS, message);
    }

    public static <T> OpenPlatResult success(String message, T data) {
        return new OpenPlatResult(Constants.SUCCESS, message, data);
    }

    public static <T> OpenPlatResult success(T data) {
        return new OpenPlatResult<>(data);
    }

    public static <T> OpenPlatResult success(Integer code, String message, T data) {
        return new OpenPlatResult<>(code, message, data);
    }

    public static OpenPlatResult fail() {
        return new OpenPlatResult(Constants.FAIL, Constants.FAIL_MSG);
    }

    public static OpenPlatResult fail(String message) {
        return new OpenPlatResult(message);
    }

    public static OpenPlatResult fail(Integer code, String message) {
        return new OpenPlatResult(code, message);
    }

    public static <T> OpenPlatResult fail(Integer code, String message, T data) {
        return new OpenPlatResult<>(code, message, data);
    }

    public Integer getCode() {
        return code;
    }

    public void setCode(Integer code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    @Override
    public String toString() {
        return "OpenPlatResult{" +
                "code=" + code +
                ", message='" + message + '\'' +
                ", data=" + data +
                '}';
    }

}
