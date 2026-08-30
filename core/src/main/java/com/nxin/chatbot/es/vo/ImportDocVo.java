package com.nxin.chatbot.es.vo;

import cn.afterturn.easypoi.excel.annotation.Excel;
import cn.afterturn.easypoi.handler.inter.IExcelDataModel;
import cn.afterturn.easypoi.handler.inter.IExcelModel;
import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * @author jinxianglong
 */
@Data
public class ImportDocVo implements Serializable, IExcelModel, IExcelDataModel {

    @Serial
    private static final long serialVersionUID = 20230408L;

    @Excel(name = "ID")
    private Long id;

    /**
     * 单位
     */
    @Excel(name = "问题")
    private String title = "";

    /**
     * 部门
     */
    @Excel(name = "答案")
    private String answer = "";

    @Excel(name = "信息")
    private String errorMsg;

    private Integer rowNum;

    @Override
    public Integer getRowNum() {
        return this.rowNum;
    }

    @Override
    public void setRowNum(Integer i) {
        this.rowNum = i;
    }

    @Override
    public String getErrorMsg() {
        return this.errorMsg;
    }

    @Override
    public void setErrorMsg(String s) {
        this.errorMsg = s;
    }
}
