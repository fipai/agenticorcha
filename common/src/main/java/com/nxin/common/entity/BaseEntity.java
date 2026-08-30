package com.nxin.common.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

@ToString(callSuper = true)
public class BaseEntity implements Serializable {
    @Serial
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private static final long serialVersionUID = 7448666061507961069L;
    /**
     * 用户id
     */
    private Long boId;

    /**
     * 开始时间
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String beginTime;

    /**
     * 结束时间
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String endTime;

    /**
     * 请求参数
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Map<String, Object> params;

    public Map<String, Object> getParams() {
        if (params == null) {
            params = new HashMap<>();
        }
        return params;
    }

    public void setParams(Map<String, Object> params) {
        this.params = params;
    }

    public String getBeginTime() {
        return beginTime;
    }

    public void setBeginTime(String beginTime) {
        this.beginTime = beginTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public Long getBoId() {
        return boId;
    }

    public void setBoId(Long boId) {
        this.boId = boId;
    }
}
