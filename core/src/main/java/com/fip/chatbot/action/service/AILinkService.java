package com.fip.chatbot.action.service;

import com.alibaba.fastjson2.JSONObject;
import com.fip.chatbot.action.vo.CourseInfo;

/**
 * 学联网服务
 */
public interface AILinkService {

        /**
         * 新增课程
         * @param courseInfo 课程信息
         * @return 课程ID
         */
        CourseInfo addCourse(JSONObject courseInfo);
}
