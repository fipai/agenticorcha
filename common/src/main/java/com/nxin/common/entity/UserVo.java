package com.nxin.common.entity;

import java.io.Serializable;
import java.util.Objects;

/**
 * Created on 2019/8/8
 *
 * @author sunlingjun
 * 用户信息样例：
 * http://files.t.nxin.com/public/yuantu/2017/6/13/84/ee444b69-d65b-4b8d-899b-07ff5c3d738b.png
 * "uid" -> "12347881616029305126"
 * "gradeName" -> "二级会员"
 * "czj" -> "530"
 * "gradePhoto" -> "public/yuantu/2017/6/13/84/ee444b69-d65b-4b8d-899b-07ff5c3d738b.png"
 * "phone" -> "13548965451"
 * "boId" -> "31315"
 * "nickName" -> "李玉福1"
 * "grade" -> "2"
 * "name" -> "李玉福"
 * "photo" -> "user/yuantu/2019/4/25/4d/d827ab39-ae22-4e52-bcae-ee089c5284d3.jpg"
 * "userType" -> "0"
 */
public class UserVo implements Serializable {
    private static final long serialVersionUID = -7678389187394754748L;
    private String loginName;
    private String uid;
    private String gradeName;
    private String czj;
    private String gradePhoto;
    private String phone;
    private String boId;
    private String nickName;
    private String grade;
    private String name;
    private String photo;
    private String userType;
    /**
     * 登录用户 1 非登录用户 0
     */
    private Boolean userTag = true;

    public UserVo() {
    }

    public UserVo(String loginName, String uid, String gradeName, String czj, String gradePhoto, String phone, String boId, String nickName, String grade, String name, String photo, String userType) {
        this.loginName = loginName;
        this.uid = uid;
        this.gradeName = gradeName;
        this.czj = czj;
        this.gradePhoto = gradePhoto;
        this.phone = phone;
        this.boId = boId;
        this.nickName = nickName;
        this.grade = grade;
        this.name = name;
        this.photo = photo;
        this.userType = userType;
    }

    public String getLoginName() {
        return loginName;
    }

    public void setLoginName(String loginName) {
        this.loginName = loginName;
    }

    public String getUid() {
        return uid;
    }

    public void setUid(String uid) {
        this.uid = uid;
    }

    public String getGradeName() {
        return gradeName;
    }

    public void setGradeName(String gradeName) {
        this.gradeName = gradeName;
    }

    public String getCzj() {
        return czj;
    }

    public void setCzj(String czj) {
        this.czj = czj;
    }

    public String getGradePhoto() {
        return gradePhoto;
    }

    public void setGradePhoto(String gradePhoto) {
        this.gradePhoto = gradePhoto;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getBoId() {
        return boId;
    }

    public void setBoId(String boId) {
        this.boId = boId;
    }

    public String getNickName() {
        return nickName;
    }

    public void setNickName(String nickName) {
        this.nickName = nickName;
    }

    public String getGrade() {
        return grade;
    }

    public void setGrade(String grade) {
        this.grade = grade;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhoto() {
        return photo;
    }

    public void setPhoto(String photo) {
        this.photo = photo;
    }

    public String getUserType() {
        return userType;
    }

    public void setUserType(String userType) {
        this.userType = userType;
    }

    public Boolean getUserTag() {
        return userTag;
    }

    public void setUserTag(Boolean userTag) {
        this.userTag = userTag;
    }

    @Override
    public String toString() {
        return "UserVo{" +
                "loginName='" + loginName + '\'' +
                ", uid='" + uid + '\'' +
                ", gradeName='" + gradeName + '\'' +
                ", czj='" + czj + '\'' +
                ", gradePhoto='" + gradePhoto + '\'' +
                ", phone='" + phone + '\'' +
                ", boId='" + boId + '\'' +
                ", nickName='" + nickName + '\'' +
                ", grade='" + grade + '\'' +
                ", name='" + name + '\'' +
                ", photo='" + photo + '\'' +
                ", userType='" + userType + '\'' +
                ", userTag='" + userTag + '\'' +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        UserVo userVo = (UserVo) o;
        return uid.equals(userVo.uid) &&
                boId.equals(userVo.boId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(uid, boId);
    }

    public String getShowName() {
        if (name != null && !name.isEmpty()) {
            return name;
        } else if (nickName != null && !nickName.isEmpty()) {
            return nickName;
        }
        return loginName;
    }
}
