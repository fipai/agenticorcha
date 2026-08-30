package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.action.service.AILinkService;

import com.nxin.chatbot.action.vo.CourseInfo;
import com.nxin.common.exception.ServiceException;
import com.nxin.common.utils.OkHttpClientManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 学联网服务实现类
 */
@Slf4j
@Service
public class AILinkServiceImpl implements AILinkService {

        public static final String AI_LINK_COURSE_ADD_URL = ConfigService.getAppConfig().getProperty("ailink.addCourseByAIUrl", "https://ztapi.t.nxin.com/api/portal/learning/course/add-by-ai");
        /**
         * 新增课程
         * @param courseInfo 课程信息
         */
        @Override
        public CourseInfo addCourse(JSONObject courseInfo) {
            // 1) 调用课程接口
            // 1.1 调用课程接口
            try {

                String response = OkHttpClientManager.postRequest(AI_LINK_COURSE_ADD_URL, courseInfo.toJSONString(),null, 5000);
                log.info("新增课程响应：{}", response);
                // 1.2 解析响应
                JSONObject jsonResponse = JSONObject.parseObject(response);
                if (jsonResponse.getIntValue("code") != 0) {
                    log.error("新增课程失败，响应：{}", jsonResponse);
                    return null;
                }
                // 1.3 提取课程ID
                CourseInfo course = jsonResponse.getJSONObject("data").to(CourseInfo.class);
                log.info("新增课程成功，课程ID：{}", course.getCourseId());
                return course;
            } catch (Exception e) {
                log.error("新增课程失败", e);
            }
            return null;
        }
}
