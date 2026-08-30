package com.nxin.chatbot.mall.converter;

import com.nxin.common.constants.Constants;
import com.nxin.common.entity.UserVo;
import org.apache.commons.lang3.StringUtils;

import java.util.Map;

/**
 * 商城 newx member 接口返回的 data 转为本系统 UserVo。
 * 映射：boId, loginName, userName->nickName, realName->name, headIcon->photo（加域名前缀）等。
 */
public final class NewxMemberToUserVoConverter {

    private NewxMemberToUserVoConverter() {
    }

    /**
     * 将 member 接口 data 转为 UserVo。boId 为空则返回 null。
     */
    public static UserVo toUserVo(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        String boId = getString(data, "boId");
        if (StringUtils.isBlank(boId)) {
            return null;
        }
        String loginName = getString(data, "loginName");
        String userName = getString(data, "userName");
        String realName = getString(data, "realName");
        String headIcon = getString(data, "headIcon");
        String mobilePhone = getString(data, "mobilePhone");
        String grade = data.get("grade") != null ? String.valueOf(data.get("grade")) : null;
        String userType = getString(data, "userType");
        String displayName = getString(data, "displayName");

        String photo = null;
        if (StringUtils.isNotBlank(headIcon)) {
            String baseUrl = Constants.BASE_PHOTO_URL != null ? Constants.BASE_PHOTO_URL : "";
            photo = headIcon.startsWith("http") ? headIcon : (baseUrl + (headIcon.startsWith("/") ? headIcon : "/" + headIcon));
        }
        String name = StringUtils.isNotBlank(realName) ? realName : (StringUtils.isNotBlank(displayName) ? displayName : userName);
        String nickName = StringUtils.isNotBlank(userName) ? userName : name;

        return new UserVo(
                StringUtils.isNotBlank(loginName) ? loginName : boId,
                null,
                null,
                null,
                photo,
                mobilePhone,
                boId,
                nickName,
                grade,
                name,
                photo,
                userType
        );
    }

    private static String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString().trim();
    }
}
