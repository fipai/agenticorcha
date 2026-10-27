package com.fip.chatbot.common.user;

import com.fip.chatbot.common.usercenter.UserArchive;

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
