package com.nxin.chatbot.user.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.user.domain.UserCardConfig;
import com.nxin.chatbot.user.domain.param.UserCardConfigParam;
import com.nxin.chatbot.user.domain.param.UserCardConfigVoParam;
import com.nxin.chatbot.user.vo.UserCardConfigVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface UserCardConfigService {

    /**
     * 用户选中的卡片列表
     * @param humanCode
     * @param userId
     * @return
     */
    List<UserCardConfigVo> selectPortalUserSelectedCardList(String humanCode, Long userId);


    /**
     * 编辑
     * @param param
     * @return
     */
    SysResult<?> updateUserCardConfig(UserCardConfigVoParam param);


    /**
     * 移除
     * @param param
     * @return
     */
    SysResult<?> removeUserCardConfig(UserCardConfig param);


    /**
     * 查询数字人绑定的所有指令 card（附属数字人这种已经做了处理）
     * @param humanCode
     * @return
     */
    List<UserCardConfigVo> selectHumanAllCardConfig(String humanCode);


}
