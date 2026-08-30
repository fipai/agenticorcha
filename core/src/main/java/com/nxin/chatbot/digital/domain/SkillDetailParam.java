package com.nxin.chatbot.digital.domain;

import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nxin.chatbot.dophin.domain.TaskDetail;
import com.nxin.chatbot.file.domain.UploadFileInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.Arrays;
import java.util.List;

/**
 * @Description: skill detail 请求参数
 * @Author: wenyongyuan
 * @Date: 2023/12/08 17:00:06
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class SkillDetailParam extends SkillDetail implements Serializable {


    /**
     * limit pageNum,pageSize
     * 分页起始位置
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer metabasePageIndex = 1;
    /**
     * 数量
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer metabasePageSize = 10;

    private List<JSONObject> inParametersList;

    private List<JSONObject> inParametersAnalysisList;

    private List<JSONObject> outParametersList;
    /**
     * 一级分类
     */
    private String  firstClassifyStr;

    /**
     * 二级分类
     */
    private String  secondClassifyStr;

    /**
     * 是否可以编辑
     */
    private boolean canEdit = true;

    /**
     * 根据sort倒序
     */
    private boolean sortDesc;

    /**
     * 查询的类型
     */
    private List<Integer> skillTypeList = Arrays.asList(1,2);


    /**
     * 脚本内容
     */
    private String content;

    /**
     * 脚本依赖内容
     */
    private String dependency;

    /**
     * 数据集文件id
     */
    private Long dsId;

    /**
     * 算法说明文件id
     */
    private Long readmeId;

    /**
     * 任务明细
     */
    private TaskDetail taskDetail;

    /**
     * 算法说明文件
     */
    private UploadFileInfo readmeFileInfo;

    /**
     * 数据集信息
     */
    private UploadFileInfo dsFileInfo;


    /**
     * 脚本表主键id
     */
    private Long  scriptRecordId;


    /**
     * 执行结果
     */
    private JSONObject executeResultObj;

    /**
     * 数据源id
     */
    private Long dataSourceConfigId;

    /**
     * 属性
     */
    private SkillProperty skillProperty;


    /**
     * 绑定的数字人名称
     */
    private String boundDigitalHumanNameStr;


    /**
     * 首页功能分类id列表
     */
    private List<Long>  homepageFunctionRelationIdList;

    /**
     * 权限中心功能主键（列表筛选入参 / 列表展示）
     */
    private String uniSphereExternalId;


    @Serial
    private static final long serialVersionUID = 1697010538000L;

}


