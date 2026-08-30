package com.nxin.chatbot.system.service;

import com.nxin.chatbot.system.dto.MenuPermissionDTO;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import com.nxin.chatbot.system.vo.QlwPermissionMenuListVo;
import com.nxin.common.entity.SysResult;

import java.util.List;
import java.util.Map;

/**
 * @author jinxianglong
 */
public interface QlwApiService {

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
    SysResult<?> getQlwCompanyListByUserId(Long boId);

    /**
     * 拉取当前企业当前人、业务线有权限的菜单结构
     *
     * @param boId 用户ID
     * @param enterpriseId 单位id
     * @return List<QlwPermissionMenuListVo>
     */
    List<QlwPermissionMenuListVo> getQlwPermissionMenuList(String boId, String enterpriseId);


    /**
     * 校验企联网权限
     * @param boId
     * @param enterpriseId
     * @param menuIds
     * @return
     */
    Map<String, QlwPermissionCheckResultVo> checkQlwPermissionList(String boId, String enterpriseId, String menuIds);


    /**
     * 根据资源id获取用户权限菜单列表
     * @param userId
     * @param enterpriseId
     * @param resourceList
     * @return
     */
    List<MenuPermissionDTO> checkMenuPermissionByResourceCode(Long userId, Long enterpriseId, List<String> resourceList);

    /**
     * 获取有权限的菜单 资源  map(没权限的已过滤)
     * @param userId
     * @param enterpriseId
     * @param codeList
     * @return
     */
    Map<String, MenuPermissionDTO> getAuthorizedMenuCodeMap(Long userId, Long enterpriseId, List<String> codeList);

}