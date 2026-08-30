package com.nxin.chatbot.common.constants;

import com.ctrip.framework.apollo.ConfigService;
import com.nxin.common.constants.Constants;

/**
 * @Description: 企联网常量
 * @Author: wenyongyuan
 * @Date: 2023/8/28
 **/
public class QlwConstants {

    /**
     * 获取已授权集团或企业列表接口---用户切换平台
     */
    public static final String QLW_USER_POWER_ENTER_BY_TAG_LIST = ConfigService.getAppConfig()
            .getProperty("qlw.user.power.enter.by.tag.list",
                    "http://open.i.nxin.com/inner/api/nxin.permission.user.power.enterbytag.list/1.0?open_req_src=agenticorcha-console-service&tagid=2302091727400000109&userid=");

    public static final String QLW_PERMISSION_MENU_LIST = ConfigService.getAppConfig()
            .getProperty("qlw.permission.menu.list",
                    "https://open.t.nxin.com/api/nxin.permission.permission.menulist.get/1.0?boid=%s&enterpriseid=%s&iplat=128&tagids=2302091727400000109");


    /**
     * 批量校验企联网权限 （只要传入的是某个集团下的某个单位 则只要单位属于这个集团 都会有权限）
     */
    public static final String QLW_PERMISSION_LIST_CHECK = ConfigService.getAppConfig()
            .getProperty("qlw.permission.list.check",
                    "http://open.i.t.nxin.com/inner/api/nxin.permission.permission.list.check/1.0?menulist=%s&boid=%s&enterpriseid=%s&open_req_src="
                            + Constants.PROJECT_NAME);

    /**
     * 查询企联网权限默认单位
     */
    public static final String PERMISSION_DEFAULT_ENTERPRISE_ID = ConfigService.getAppConfig()
            .getProperty("permission.default.enterprise.id",
                    "34086739144001641");
}
