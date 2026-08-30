package com.nxin.chatbot.system.domain;

import cn.afterturn.easypoi.excel.annotation.Excel;
import com.nxin.common.entity.PageInfo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

public class SysDictType extends PageInfo implements Serializable {
    @Serial
    private static final long serialVersionUID = 6174383385444723725L;
    @Excel(name = "字典主键")
    private Long dictId;

    @NotBlank(message = "字典名称不能为空")
    @Size(min = 1, max = 100, message = "字典名称长度为1-100")
    @Excel(name = "字典名称")
    private String dictName;
    @NotBlank(message = "字典类型不能为空")
    @Size(min = 1, max = 100, message = "字典类型长度为1-100")
    @Excel(name = "字典类型")
    private String dictType;

    @Excel(name = "状态", replace = {"正常_true","停用_false"})
    private Boolean status;
    @Excel(name = "创建者")
    private String createBy;
    @Excel(name = "创建时间", exportFormat = "yyyy-MM-dd HH:mm:ss", width = 20)
    private Date createTime;
    @Excel(name = "更新者")
    private String updateBy;
    @Excel(name = "更新时间", exportFormat = "yyyy-MM-dd HH:mm:ss", width = 20)
    private Date updateTime;
    @Excel(name = "备注")
    private String remark;


    public Long getDictId() {
        return dictId;
    }

    public void setDictId(Long dictId) {
        this.dictId = dictId;
    }

    public String getDictName() {
        return dictName;
    }

    public void setDictName(String dictName) {
        this.dictName = dictName == null ? null : dictName.trim();
    }

    public String getDictType() {
        return dictType;
    }

    public void setDictType(String dictType) {
        this.dictType = dictType == null ? null : dictType.trim();
    }

    public Boolean getStatus() {
        return status;
    }

    public void setStatus(Boolean status) {
        this.status = status;
    }

    public String getCreateBy() {
        return createBy;
    }

    public void setCreateBy(String createBy) {
        this.createBy = createBy == null ? null : createBy.trim();
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy == null ? null : updateBy.trim();
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark == null ? null : remark.trim();
    }
}