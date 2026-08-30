package com.nxin.chatbot.common.user.impl;

import cn.dbn.userCenter.client.UserCenterClient;
import cn.dbn.userCenter.domain.ActionResult;
import cn.dbn.userCenter.domain.UserArchive;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.user.UserService;
import com.nxin.chatbot.common.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

/**
 * @Description: 用户信息
 * @Author: wenyongyuan
 * @Date: 2024/1/23
 **/
@Service
@Slf4j
public class UserServiceImpl implements UserService {

    private static final String FILES_DOMAIN = ConfigService.getAppConfig().getProperty("files.domain", "");

    @Resource
    private UserCenterClient userCenterClient;

    public String getName(long boId){
        ActionResult<UserArchive> userArchive = userCenterClient.getUserArchive(boId);
        if (null == userArchive){
            return "";
        }
        UserArchive data = userArchive.getData();
        if (null == data){
            return "";
        }
        String realName = data.getRealName();
        if (StringUtils.isNotBlank(realName)){
            return realName;
        }
        String nickName = data.getNickName();
        return StringUtils.isBlank(nickName)? data.getLoginName(): nickName;
    }

    public UserArchive getUserInfo(long boId){
        ActionResult<UserArchive> userArchive = userCenterClient.getUserArchive(boId);
        if (null == userArchive || null == userArchive.getData()){
            return null;
        }
        return userArchive.getData();
    }

    @Override
    public String getName(UserArchive userArchive) {
        if (null  == userArchive){
            return null;
        }
        if (StringUtils.isNotBlank(userArchive.getRealName())){
            return userArchive.getRealName();
        }
        if (StringUtils.isNotBlank(userArchive.getNickName())){
            return userArchive.getNickName();
        }
        return userArchive.getLoginName();
    }

    @Override
    public String getImage(UserArchive userArchive) {
        if (null == userArchive){
            return null;
        }
        if (StringUtils.isNotBlank(userArchive.getImage())){
          return FILES_DOMAIN + userArchive.getImage();
        }
        return null;
    }
}
