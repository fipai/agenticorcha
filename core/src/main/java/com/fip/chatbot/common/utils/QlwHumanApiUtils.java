package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.HashMap;

/**
 * @Classname QlwHumanApiUtils
 * @Description 企联网人力api 工具类
 * @Date 2022/9/5 10:54
 * @Author WenYongYuan
 */
@Slf4j
public class QlwHumanApiUtils {

    /**
     * 企联网根据集团id和姓名查询用户列表
     * @param groupId
     * @param name(模糊查询)
     * @return  {
     *             "PositionName": "副总裁",
     *             "PostName": "测试4",
     *             "RankName": "10级",
     *             "QQ": "185291029",
     *             "WeChat": "12WEQWg",
     *             "Photo": "http://nfs.nxin.com/FgJYcI8pTpOQMPG_t96Ww7W6AYeo",
     *             "DescribeInformation": "身份证12\n3QWEQWjh",
     *             "Gender": 0,
     *             "EnterpriseID": "634086739144001721",
     *             "PersonID": "5",//人员id
     *             "UserID": "25788", // 用户中心ID
     *             "PersonName": "李明测试",
     *             "MarketID": "1802261503440000101",
     *             "MarketName": "助农二车间",
     *             "IDCard": null, //身份证号
     *             "CellPhone": "15010130050",
     *             "Email": "123@nxin.com",
     *             "PersonState": "0",  //员工在职状态 ； 离职：   201610290104402103
     *             "LoginName": "dbnlm008", //登录名
     *             "EnterpriseName": "北京助农",
     *             "IDType": "0",
     *             "PID": "0",
     *             "RankID": "0"
     *         }
     */
    public static SysResult<?> getGroupUserInfoList(String groupId, String name) {
        if (StringUtils.isBlank(groupId) || StringUtils.isBlank(name)) {
            log.error("getGroupUserInfoList() groupId：【{}】或者 name:【{}】为空", groupId, name);
            return SysResult.fail("集团id和姓名不能为空！");
        }
        try {
            String url = ConstantConfig.GATEWAY_INNER_URL + "inner/api/nxin.qlwhr.person.getinfos/4.0";
            long tamp = System.currentTimeMillis();
            HashMap<String, String> params = new HashMap<>();
            params.put("open_appId", ConstantConfig.GATEWAY_APP_ID);
            params.put("open_timestamp", tamp + "");
            params.put("open_req_src", Constants.PROJECT_NAME);
            params.put("groupid", groupId);
            params.put("name", name);
            // 是否在职
            params.put("isonjob", String.valueOf(true));
            String secret = ConstantConfig.GATEWAY_APP_SECRET + tamp;
            String encryptSecret = MD5.encryption(secret);
            params.put("open_accessToken", encryptSecret);
            //查询部门信息
            String result = HttpClientService.doPostForm(url, null, params);
            JSONObject jsonObject = JSONObject.parseObject(result);
            Integer code = jsonObject.getInteger("code");
            if (code == 0) {
                return SysResult.success(jsonObject.getJSONArray("data"));
            } else {
                log.error("企联网人力根据集团和姓名 查询用户信息列表异常, result:【{}】", result);
                return SysResult.fail(jsonObject.getString("msg"));
            }
        } catch (RuntimeException e) {
            log.error("企联网人力根据集团和姓名查询用户信息列表异常", e);
            return SysResult.fail("企联网人力根据集团和姓名查询用户信息列表异常");
        }
    }



}
