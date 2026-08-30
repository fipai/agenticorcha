package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.vo.IndexParams;
import com.nxin.common.entity.SysResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 猪联网业务接口相关
 *
 * @author slj
 * @date 2023/04/27 10:49
 **/
@RestController
@RequestMapping("/api/zlw/v1/")
public class ZlwController {

    /**
     * 1、猪场指标
     *
     * @return 指标数据
     */
    @PostMapping("farms/index")
    public SysResult<?> getAttendance(@RequestBody IndexParams indexParams) {

        return SysResult.success("XXX猪场：psy=23，.......");
    }

}
