package com.nxin.chatbot.common.user;

import cn.dbn.userCenter.domain.UserArchive;

public interface UserService {

    /**
     * 获取用户名
     * @param boId
     * @return
     */
   String getName(long boId);

    /**
     * 获取用户信息
     * @param boId
     * @return
     */
   UserArchive getUserInfo(long boId);


   String getName(UserArchive userArchive);


   String getImage(UserArchive userArchive);
}
