package com.nxin.common.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * 分页工具类
 *
 * @author sunlingjun
 * @date 2021-09-24
 */
@ToString(callSuper = true)
public class PageInfo extends BaseEntity implements Serializable {
    @Serial
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private static final long serialVersionUID = 6330695097081860996L;
    /**
     * limit pageNum,pageSize
     * 分页起始位置
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer pageNum = 1;
    /**
     * 数量
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer pageSize = 10;

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        if (null != pageSize && pageSize > 0) {
            this.pageSize = pageSize;
        }
    }

    public Integer getPageNum() {
        return (pageNum - 1) * pageSize;
    }

    public void setPageNum(Integer pageNum) {
        if (null != pageNum && pageNum > 0) {
            this.pageNum = pageNum;
        }
    }

    /**
     * 用户请求的页码（1-based），与 {@link #getPageNum()} 返回的 SQL offset 区分。
     */
    public Integer getPageIndex() {
        return pageNum;
    }

}
