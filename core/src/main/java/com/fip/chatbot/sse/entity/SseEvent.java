package com.nxin.chatbot.sse.entity;

import org.springframework.context.ApplicationEvent;

import java.util.Objects;

/**
 * 事件类
 *
 * @author slj
 * @date 2022/09/07 17:21
 **/
public class SseEvent<T> extends ApplicationEvent {
    private int code;
    private String sseId;
    private T msg;

    public SseEvent(Object source) {
        super(source);
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getSseId() {
        return sseId;
    }

    public void setSseId(String sseId) {
        this.sseId = sseId;
    }

    public T getMsg() {
        return msg;
    }

    public void setMsg(T msg) {
        this.msg = msg;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SseEvent)) {
            return false;
        }
        SseEvent<?> sseEvent = (SseEvent<?>) o;
        return getCode() == sseEvent.getCode() && Objects.equals(getSseId(), sseEvent.getSseId()) && Objects.equals(getMsg(), sseEvent.getMsg());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getCode(), getSseId(), getMsg());
    }

    @Override
    public String toString() {
        return "SseEvent{" +
                "code=" + code +
                ", sseId='" + sseId + '\'' +
                ", msg=" + msg +
                '}';
    }
}

