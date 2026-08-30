package com.nxin.chatbot.common.base;


import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.UserVo;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jasig.cas.client.authentication.AttributePrincipal;
import org.jasig.cas.client.util.AssertionHolder;
import org.jasig.cas.client.validation.Assertion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;


/**
 * Created on 2018/4/10.
 *
 * @author lyf
 */
@Slf4j
@Data
@Component
public class BaseController {

    private static Logger logger = LoggerFactory.getLogger(BaseController.class);

    protected UserVo getCasLoginUser() {
        Assertion assertion = AssertionHolder.getAssertion();
        if (null == assertion) {
            logger.warn("assertion is null!");
            return null;
        }
        AttributePrincipal sysPrincipal = assertion.getPrincipal();
        Map<String, Object> loginMap = sysPrincipal.getAttributes();
        if (null == loginMap || loginMap.isEmpty()) {
            logger.warn("loginMap is null!");
            return null;
        }
        String loginName = sysPrincipal.getName();
        String uid = loginMap.containsKey("uid") ? loginMap.get("uid").toString() : null;
        String gradeName = loginMap.containsKey("gradeName") ? loginMap.get("gradeName").toString() : null;
        String czj = loginMap.containsKey("czj") ? loginMap.get("czj").toString() : null;
        String gradePhoto = loginMap.containsKey("gradePhoto") ? Constants.BASE_PHOTO_URL + loginMap.get("gradePhoto") : null;
        String phone = loginMap.containsKey("phone") ? loginMap.get("phone").toString() : null;
        String boId = loginMap.containsKey("boId") ? loginMap.get("boId").toString() : null;
        String nickName = loginMap.containsKey("nwerickName") ? loginMap.get("nickName").toString() : null;
        String grade = loginMap.containsKey("grade") ? loginMap.get("grade").toString() : null;
        String name = loginMap.containsKey("name") ? loginMap.get("name").toString() : null;
        String photo = loginMap.containsKey("photo") ? Constants.BASE_PHOTO_URL + loginMap.get("photo") : null;
        String userType = loginMap.containsKey("userType") ? loginMap.get("userType").toString() : null;
        return new UserVo(loginName, uid, gradeName, czj, gradePhoto, phone, boId, nickName, grade, name, photo, userType);
    }

    /** 与 MallAuthFilter 中 attribute 名称一致，供 getLoginUser 使用 */
    public static final String REQUEST_ATTR_EX_LOGIN_USER = "exLoginUser";

    /**
     * 优先取 /api/ex/ 商城认证注入的用户，若无则取 CAS 登录用户。
     */
    protected UserVo getLoginUser(HttpServletRequest request) {
        if (request != null) {
            UserVo ex = (UserVo) request.getAttribute(REQUEST_ATTR_EX_LOGIN_USER);
            if (ex != null) {
                return ex;
            }
        }
        return getCasLoginUser();
    }

    protected Long getLoginUserBoId(HttpServletRequest request) {
        UserVo loginUser = request != null ? getLoginUser(request) : getCasLoginUser();
        if (null != loginUser) {
            return Long.parseLong(loginUser.getBoId());
        }
        return null;
    }

    protected Long getLoginUserBoId() {
        UserVo loginUser = getCasLoginUser();
        if (null != loginUser) {
            return Long.parseLong(loginUser.getBoId());
        }
        return null;
    }

    /**
     * 先取名称如果没有取登录名
     * @return
     */
    protected String getName() {
        UserVo loginUser = getCasLoginUser();
        if (null != loginUser) {
            return StringUtils.isBlank(loginUser.getName()) ? loginUser.getLoginName() : loginUser.getName();
        }
        return null;
    }

    public static Map<String, Object> getParameterRequest(HttpServletRequest request) throws Exception {
        Map<String, Object> paramMap = new HashMap<String, Object>();
        Enumeration<String> names = request.getParameterNames();
        for (Enumeration<String> e = names; e.hasMoreElements(); ) {
            String thisName = e.nextElement();
            String thisValue = URLDecoder.decode(request.getParameter(thisName), StandardCharsets.UTF_8);
            paramMap.put(thisName, thisValue);
        }
        if (!StringUtils.isEmpty(request.getHeader(Constants.CONTENT_TYPE)) && request.getHeader(Constants.CONTENT_TYPE).contains(Constants.APPLICATION_JSON)) {
            String bodyParam = getBodyParam(request);
            if (!StringUtils.isEmpty(bodyParam)) {
                Map map = JSONObject.parseObject(bodyParam, Map.class);
                paramMap.putAll(map);
            }
        }
        return paramMap;
    }
    private static String getBodyParam(HttpServletRequest request) {
        BufferedReader br = null;
        try {
            br = request.getReader();
            String str, result = "";
            while ((str = br.readLine()) != null) {
                result += str;
            }
            return result;
        } catch (Exception e) {
            logger.error("获取body参数异常", e);
        } finally {
            if (null != br) {
                try {
                    br.close();
                } catch (IOException e) {
                    logger.warn("关闭BufferedReader异常", e);
                }
            }
        }
        return "";
    }

    public static String getCookie(HttpServletRequest request) {
        return request.getHeader("Cookie");
    }
}
