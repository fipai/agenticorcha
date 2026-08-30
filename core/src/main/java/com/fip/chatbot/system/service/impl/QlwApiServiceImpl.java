package com.nxin.chatbot.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.constants.QlwConstants;
import com.nxin.chatbot.system.dto.MenuPermissionDTO;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import com.nxin.chatbot.system.vo.QlwPermissionMenuListVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.nxin.common.constants.Constants.*;

/**
 * request qlw api service impl
 *
 * @author jinxianglong
 */
@Slf4j
@Service
public class QlwApiServiceImpl implements QlwApiService {

    /**
     * 根据用户ID获取企联网所有的公司
     *
     * @param boId 用户ID
     * @return {
     *              "GroupName":"农信集团",
     *              "EnterpriseName":"农信互联公司",
     *              "pigFarm":[],
     *              "EnterpriseID":"634086739144001641",
     *              "GroupID":"957088881000000"
     *         }
     */
    @Override
    public SysResult<?> getQlwCompanyListByUserId(Long boId) {
        try {
            String request = OkHttpClientManager.getRequest(QlwConstants.QLW_USER_POWER_ENTER_BY_TAG_LIST + boId,
                null, DEFAULT_TIMEOUT);
            JSONObject jsonObject = JSON.parseObject(request);
            if (!jsonObject.containsKey(DATA)) {
                return SysResult.fail(ERROR_CODE_1024, "未获取到企业列表，稍后重试！");
            }
            return SysResult.success(jsonObject.getJSONObject("date"));
        } catch (Exception e) {
            log.error("getQlwCompanyListByUserId error ", e);
            return SysResult.fail(ERROR_CODE_1024, "获取企业列表错误，稍后重试！");
        }
    }

    /**
     * 拉取当前企业当前人、业务线有权限的菜单结构  无须
     *
     * @param boId 用户ID
     * @param enterpriseId 单位id
     * @return QlwPermissionMenuListVo List
     */
    @Override
    public List<QlwPermissionMenuListVo> getQlwPermissionMenuList(String boId,
                                                                  String enterpriseId) {
        try {
            String url = String.format(QlwConstants.QLW_PERMISSION_MENU_LIST, boId, enterpriseId);
            String request = OkHttpClientManager.getRequest(url,
                null, DEFAULT_TIMEOUT);
            JSONObject jsonObject = JSON.parseObject(request);
            if (!jsonObject.containsKey(DATA)) {
                return Collections.emptyList();
            }
            return JSON.parseArray(jsonObject.getString(DATA),
                QlwPermissionMenuListVo.class);
        } catch (Exception e) {
            log.error("getQlwCompanyListByUserId error ", e);
            return Collections.emptyList();
        }
    }
    @Override
    public Map<String, QlwPermissionCheckResultVo> checkQlwPermissionList(String boId, String enterpriseId, String menuIds) {
        try {
            String url = String.format(QlwConstants.QLW_PERMISSION_LIST_CHECK, menuIds, boId, enterpriseId);
            log.info("请求地址是：【{}】", url);
            String request = OkHttpClientManager.getRequest(url,
                    null, DEFAULT_TIMEOUT);
            JSONObject jsonObject = JSON.parseObject(request);
            if (!jsonObject.containsKey(DATA)) {
                return Collections.emptyMap();
            }
            List<QlwPermissionCheckResultVo> qlwPermissionCheckResultVos = JSON.parseArray(jsonObject.getString(DATA),
                    QlwPermissionCheckResultVo.class);
           return qlwPermissionCheckResultVos.stream().collect(Collectors.toMap(QlwPermissionCheckResultVo::getMenuID, Function.identity(), (key1, key2) -> key1));
        } catch (Exception e) {
            log.error("checkQlwPermissionList error ", e);
            return Collections.emptyMap();
        }
    }

    public void getQlwMenuInfoByIds(List<QlwPermissionMenuListVo> menuList) {
        if (CollectionUtils.isEmpty(menuList)) {
            return;
        }
        CountDownLatch latch = new CountDownLatch(menuList.size());
        menuList.forEach(m -> CompletableFuture.runAsync(() -> {
        }));
        try {
            latch.await();
        } catch (InterruptedException e) {
            log.error("getQlwMenuInfoByIds error.", e);
        }
    }

    public List<MenuPermissionDTO> checkMenuPermissionByResourceCode(Long userId, Long enterpriseId, List<String> resourceList) {
        String url = ConstantConfig.GATEWAY_INNER_URL + "inner/api/nxin.permission.getpower.menu.byprive.list/1.0?open_req_src=chatbot";
        com.alibaba.fastjson.JSONObject param = new com.alibaba.fastjson.JSONObject();
        param.put("BO_ID", userId);
        param.put("EnterID", enterpriseId);
        param.put("MenuList", resourceList);
        HashMap<String, String> headerParam = new HashMap<>();
        headerParam.put("Referer", "https://chatapi.nxin.com/");
        String s = HttpClientService.doPostJson(url, headerParam, param.toString());
        JSONObject jsonObject = JSONObject.parseObject(s);
        Integer code = jsonObject.getInteger("code");
        if (0 == code) {
            JSONArray jsonArray = jsonObject.getJSONArray("data");
            return JSONArray.parseArray(jsonArray.toString(), MenuPermissionDTO.class);
        }
        log.error("checkMenuPermissionByResourceCode() 获取用户权限列表异常, url：【{}】,response:【{}】", url, s);
        return new ArrayList<>();
    }

    @Override
    public Map<String, MenuPermissionDTO> getAuthorizedMenuCodeMap(Long userId, Long enterpriseId, List<String> codeList) {
        if (CollectionUtils.isEmpty(codeList)){
            return new HashMap<>();
        }
        List<MenuPermissionDTO> menuPermissionDTOS = this.checkMenuPermissionByResourceCode(userId, enterpriseId, codeList);
        if (CollectionUtils.isEmpty(menuPermissionDTOS)) {
            return new HashMap<>();
        }
        Map<String, MenuPermissionDTO> menuPermissionDTOMap = menuPermissionDTOS.stream()
                .filter(item -> item.getCode() != null && Integer.parseInt(item.getCode()) > 0)
                .collect(Collectors.toMap(MenuPermissionDTO::getPrivCode, Function.identity(), (key1, key2) -> key1));
        if (CollectionUtils.isEmpty(menuPermissionDTOMap)) {
            log.warn("用户：【{}】,企业：【{}】,有权限的菜单为空", userId, enterpriseId);
            return new HashMap<>();
        }
        return menuPermissionDTOMap;
    }


}