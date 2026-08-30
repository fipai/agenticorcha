package com.nxin.common.entity;


import com.nxin.common.constants.Constants;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统一系统返回结果
 * @author sunlingjun
 * @date 2018-06-30
 * @date 2024-08-15 优化
 */
@Setter
@Getter
public class SysResult<T> implements Serializable {

    @Serial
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
    private String msg;
    /**
     * 响应中的数据
     */
    private T data;

    public SysResult() {
    }

    private SysResult(T data) {
        this.code = Constants.SUCCESS;
        this.msg = Constants.SUCCESS_MSG;
        this.data = data;
    }

    private SysResult(String msg) {
        this.code = Constants.FAIL;
        this.msg = msg;
    }

    private SysResult(Integer code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    public SysResult(Integer code, String msg, T data) {
        this.code = code;
        this.msg = msg;
        this.data = data;
    }

    public static SysResult<?> success() {
        return new SysResult<>(Constants.SUCCESS, Constants.SUCCESS_MSG);
    }

    public static SysResult<?> success(String msg) {
        return new SysResult<>(Constants.SUCCESS, msg);
    }

    public static <T> SysResult<?> success(String msg, T data) {
        return new SysResult<>(Constants.SUCCESS, msg, data);
    }

    public static <T> SysResult<?> success(T data) {
        return new SysResult<>(data);
    }

    public static <T> SysResult<?> success(Integer code, String msg, T data) {
        return new SysResult<>(code, msg, data);
    }

    public static SysResult<?> fail() {
        return new SysResult<>(Constants.FAIL, Constants.FAIL_MSG);
    }
    public boolean isFail() {
       return code!= 0;
    }
    public boolean isSuccess() {
        return code == 0;
    }

    public static SysResult<?> fail(String msg) {
        return new SysResult<>(msg);
    }

    public static SysResult<?> fail(Integer code, String msg) {
        return new SysResult<>(code, msg);
    }

    public static <T> SysResult<?> fail(Integer code, String msg, T data) {
        return new SysResult<>(code, msg, data);
    }

    @Override
    public String toString() {
        return "SysResult{" +
                "code=" + code +
                ", msg='" + msg + '\'' +
                ", data=" + data +
                '}';
    }

}