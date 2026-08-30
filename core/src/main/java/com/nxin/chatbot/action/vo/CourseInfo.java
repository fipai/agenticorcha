package com.nxin.chatbot.action.vo;

import lombok.Data;

@Data
public class CourseInfo {
    /**
     * 课程ID.
     */
    private Long courseId;
    /**
     * 课程编码.
     */
    private String courseCode;

    /**
     * 课程名称.
     */
    private String courseTitle;

     /**
     * 消息.
     */
    private String msg;

    @Override
    public String toString() {
        return "CourseInfo{" +
                "courseId=" + courseId +
                ", courseCode='" + courseCode + '\'' +
                ", courseTitle='" + courseTitle + '\'' +
                '}';
    }
}
