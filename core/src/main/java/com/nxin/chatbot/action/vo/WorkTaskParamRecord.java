package com.nxin.chatbot.action.vo;


import com.alibaba.fastjson2.JSONObject;

import java.util.List;

/**
 * @Description: 创建工作任务请求参数
 * {
 * 	"Subject": "任务主题001", //必填：任务主题 不能超过30个字
 * 	"Description": "主题描述",//任务描述 不能超过10000个字符
 * 	"NeedCheck": false,//是否需要验收 默认否
 * 	"OwnerID": "25788",//必填：发布人 网关自动获取
 * 	"EnterpriseID":"634086739144001721",//必填：所属单位Id
 * 	"TaskTypeId":1,//任务类型Id
 * 	"ModuleId":1,//任务所属模块Id
 * 	"BeginTime":"",//任务开始时间
 * 	"ExpiryTime":"",//任务截至时间
 * 	"Priority":"202002191642000011",
 * 	//任务优先级 默认普通 新增时非必填，编辑时必填 枚举 普通:202002191642000011 紧急:202002191642000012 非常紧急:202002191642000013
 * 	"ExtendList":[       {         "ExtendType":"202002191742000011",//负责人 最多1位         "ExtendValue":"25788"       },
 * 	{         "ExtendType":"202002191742000012",//参与人1 多位参与人         "ExtendValue":"1260464"       },       {         "ExtendType":"202002191742000012",//参与人2 多位参与人         "ExtendValue":"1271599"       },        {         "ExtendType":"202002191742000012",//参与人3 多位参与人         "ExtendValue":"73936"       }     ],//扩展值集合     "FileList":[         {         "Guid":"C4421050-C0BF-24D7-10B4-3963AA6AAECB",//必填：Guid 全球唯一关键字         "Type":1,//必填：类型（1/照片，2/其他）         "FileName":"00372d6f-0b53-4122-88a7-3231e2e64058.jpg",//必填：文件名         "FileType":"",//应用ID         "FilePath":"https://files.nxin.com/user/yuantu/2021/9/3/59/00372d6f-0b53-4122-88a7-3231e2e64058.jpg" //必填：文件路径         }     ]//附件列表集合 } 格式化一下
 * @Author: wenyongyuan
 * @Date: 2025/8/19
 **/
public record WorkTaskParamRecord(
        String Subject,
        String Description,
        // 指派人
        Long OwnerID,
        Long EnterpriseID,
        List<JSONObject> ExtendList
) {
}
