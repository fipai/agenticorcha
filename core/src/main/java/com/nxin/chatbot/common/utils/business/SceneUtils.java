package com.nxin.chatbot.common.utils.business;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @Description: 场景相关 高君宇
 * @Author: wenyongyuan
 * @Date: 2025/11/13
 **/
@Slf4j
public class SceneUtils {


    /**
     * 获取用户已被授权的场景列表
     *
     * @param userId
     * @return
     */
    private static List<JSONObject> reqUserSceneList(Long userId) {
        try {
            String reqUrl = String.format(ConstantConfig.GATEWAY_URL + "/api/nxin.nltosql.manage.env.auth/1.0?user_id=%d&show_env_info=true", userId);
            String resp = HttpClientService.doGet(reqUrl, Collections.emptyMap(), 5);
            if (StringUtils.isBlank(resp)) {
                return Collections.emptyList();
            }
            if (null == JSONObject.parseObject(resp).get("data")) {
                return Collections.emptyList();
            }
            return JSONObject.parseObject(resp).getJSONArray("data").toList(JSONObject.class);
        } catch (RuntimeException e) {
            log.error("reqUserSceneList() error, userId:{}", userId, e);
            return Collections.emptyList();
        }
    }


    /**
     * 获取用户已被授权的场景列表
     *
     * @param userId
     * @return
     */
    public static List<FunctionDetailVo> getUserSceneList(Long userId) {
        List<JSONObject> jsonObjects = reqUserSceneList(userId);
        if (CollectionUtils.isEmpty(jsonObjects)) {
            return Collections.emptyList();
        }
        List<FunctionDetailVo> resultList = new ArrayList<>();
        for (JSONObject jsonObject : jsonObjects) {
            FunctionDetailVo vo = new FunctionDetailVo();
            vo.setDataPermissionName(jsonObject.getString("env_name"));
            vo.setDataPermissionDescription(jsonObject.getString("env_desc"));
            vo.setType(3);
            resultList.add(vo);
        }
        return resultList;
    }


}
