package com.nxin.chatbot.action.domain;

import java.util.Objects;

/**
 * 部门信息 Dto
 *
 * @author slj
 * @date 2023/07/20 18:01
 **/
public class DepartmentDto {


    /**
     * marketid
     * marketname
     * marketfullname
     * enterpriseid
     * enterprisename
     * enterprisefullname
     */

    private Long marketId;
    private String marketName;
    private String marketFullName;
    private Long enterpriseId;
    private String enterpriseName;
    private String enterpriseFullName;

    public Long getMarketId() {
        return marketId;
    }

    public void setMarketId(Long marketId) {
        this.marketId = marketId;
    }

    public String getMarketName() {
        return marketName;
    }

    public void setMarketName(String marketName) {
        this.marketName = marketName;
    }

    public String getMarketFullName() {
        return marketFullName;
    }

    public void setMarketFullName(String marketFullName) {
        this.marketFullName = marketFullName;
    }

    public Long getEnterpriseId() {
        return enterpriseId;
    }

    public void setEnterpriseId(Long enterpriseId) {
        this.enterpriseId = enterpriseId;
    }

    public String getEnterpriseName() {
        return enterpriseName;
    }

    public void setEnterpriseName(String enterpriseName) {
        this.enterpriseName = enterpriseName;
    }

    public String getEnterpriseFullName() {
        return enterpriseFullName;
    }

    public void setEnterpriseFullName(String enterpriseFullName) {
        this.enterpriseFullName = enterpriseFullName;
    }

    public DepartmentDto() {
    }

    public DepartmentDto(Long marketId, String marketName, Long enterpriseId, String enterpriseName) {
        this.marketId = marketId;
        this.marketName = marketName;
        this.enterpriseId = enterpriseId;
        this.enterpriseName = enterpriseName;
    }

    public DepartmentDto(Long marketId, String marketName, String marketFullName, Long enterpriseId, String enterpriseName, String enterpriseFullName) {
        this.marketId = marketId;
        this.marketName = marketName;
        this.marketFullName = marketFullName;
        this.enterpriseId = enterpriseId;
        this.enterpriseName = enterpriseName;
        this.enterpriseFullName = enterpriseFullName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DepartmentDto)) {
            return false;
        }
        DepartmentDto that = (DepartmentDto) o;
        return marketId.equals(that.marketId) && marketName.equals(that.marketName) && Objects.equals(marketFullName, that.marketFullName) && enterpriseId.equals(that.enterpriseId) && Objects.equals(enterpriseName, that.enterpriseName) && Objects.equals(enterpriseFullName, that.enterpriseFullName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(marketId, marketName, marketFullName, enterpriseId, enterpriseName, enterpriseFullName);
    }

    @Override
    public String toString() {
        return "DepartmentDto{" +
                "marketId=" + marketId +
                ", marketName='" + marketName + '\'' +
                ", marketFullName='" + marketFullName + '\'' +
                ", enterpriseId='" + enterpriseId + '\'' +
                ", enterpriseName='" + enterpriseName + '\'' +
                ", enterpriseFullName='" + enterpriseFullName + '\'' +
                '}';
    }
}
