package com.nxin.chatbot.architecture;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.client.ApiSetClient;
import com.nxin.chatbot.common.client.ArchitecturePdpiToken;
import com.nxin.chatbot.common.client.ArchitecturePrivilegesClient;
import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import com.nxin.chatbot.common.jwt.JwtPayloadSnapshot;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

/**
 * @Description: 新权限中心相关
 * @Author: wenyongyuan
 * @Date: 2026/4/20
 **/
@SpringBootTest
public class ArchitectureTest {

    @Resource
    private ArchitecturePrivilegesClient architecturePrivilegesClient;
    @Resource
    private ApiSetClient apiSetClient;
    @Resource
    private ArchitecturePrivilegesConfigAccessor architecturePrivilegesConfigAccessor;


    @Test
    public void testOfMetabase() {
        String cookie = "NX_LOG=6c47cb3451cb45399036573d8e3a6e6e; __bid_n=1922d9d77d16096df1ff1c; sensorsdata2015jssdkcross=%7B%22distinct_id%22%3A%2219c4fb1e6a4b1a-0b63cd26b2d05-26061d51-2073600-19c4fb1e6a52818%22%2C%22first_id%22%3A%22%22%2C%22props%22%3A%7B%22%24latest_traffic_source_type%22%3A%22%E8%87%AA%E7%84%B6%E6%90%9C%E7%B4%A2%E6%B5%81%E9%87%8F%22%2C%22%24latest_search_keyword%22%3A%22%E6%9C%AA%E5%8F%96%E5%88%B0%E5%80%BC%22%2C%22%24latest_referrer%22%3A%22https%3A%2F%2Fwww.baidu.com%2Flink%22%7D%2C%22identities%22%3A%22eyIkaWRlbnRpdHlfY29va2llX2lkIjoiMTljNGZiMWU2YTRiMWEtMGI2M2NkMjZiMmQwNS0yNjA2MWQ1MS0yMDczNjAwLTE5YzRmYjFlNmE1MjgxOCJ9%22%2C%22history_login_id%22%3A%7B%22name%22%3A%22%22%2C%22value%22%3A%22%22%7D%2C%22%24device_id%22%3A%2219c4fb1e6a4b1a-0b63cd26b2d05-26061d51-2073600-19c4fb1e6a52818%22%7D; Hm_lvt_552dc469f41a8cdde31652fba0e1a1ed=1774865267,1776134645,1776393597; _cas_sid=CR0gxRVpvpoB1KwN1_4kWCI5v9TsixV8iOBs; _cas_uid=16169775528221319084; _cas_t_sid=SROwOOM6Bhoykon_cdJltF6xPDeBTss-wb8k; _cas_t_uid=12351580551822475779; nxin_stat_ss=6Z66E5S4QK_6_1776748918304";
        JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        // 只要这个接口有权限 那么他就有权限
        String menuId = StringUtils.defaultString(
                architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "registerFunctionFunctionId"));
        String groupId = StringUtils.defaultString(
                architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "defaultGroupId"));
        Long groupIdLong = StringUtils.isNotBlank(groupId) ? Long.parseLong(groupId.trim()) : null;
        ArchitecturePdpiToken architecturePdpiToken = architecturePrivilegesClient.fetchPdpiAccessToken(
                cookie, menuId, groupIdLong, 0L);
        String token = architecturePdpiToken.token();
        JwtPayloadSnapshot jwtPayloadSnapshot = architecturePrivilegesClient.parseJwtBasicInfo(token);
        System.out.printf("jwtPayloadSnapshot: %s%n", jwtPayloadSnapshot);
        List<JSONObject> jsonObjects = apiSetClient.fetchBatch("Bearer " + token, List.of("3734399107750487507"));
        System.out.printf("jsonObjects: %s%n", jsonObjects);
    }

}
