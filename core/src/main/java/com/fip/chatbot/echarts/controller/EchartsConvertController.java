package com.nxin.chatbot.echarts.controller;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.echarts.service.EchartsExportService;
import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

/**
 * echarts服务端成图管理
 *
 * @author slj
 * @date 2023/12/13 14:54
 **/
@RestController
@RequestMapping("/api/echarts/v1/")
public class EchartsConvertController {


    private static final Logger logger = LoggerFactory.getLogger(EchartsConvertController.class);
    @Resource
    private EchartsExportService echartsExportService;

    /**
     * 1、echarts 生成图片
     * @param convertParams 对话参数
     * @return 对话信息
     */
    @RequestMapping("convert/png")
    public SysResult<?> convertPng(@RequestBody ConvertParams convertParams) {
        try {
            String url = echartsExportService.echartsConvert(convertParams);
            if (StringUtils.isEmpty(url)) {
                return SysResult.fail("图片生成异常");
            }
            return SysResult.success(Constants.SUCCESS_MSG,url);
        } catch (IllegalArgumentException e) {
            logger.info("【参数异常】{}", e.getMessage());
            return SysResult.fail(e.getLocalizedMessage());
        } catch (RuntimeException e) {
            logger.error("【echarts 生成图片】接口异常:{}", e.getMessage());
            return SysResult.fail("服务异常");
        }
    }
}
