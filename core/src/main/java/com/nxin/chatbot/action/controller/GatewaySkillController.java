package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.service.GatewayService;
import com.nxin.chatbot.action.vo.GatewayQueryParam;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * @Description: 封装网关的技能
 * @Author: wenyongyuan
 * @Date: 2025/8/19
 **/
@RestController
@RequestMapping("/api/gatewaySkill/v1/")
@Slf4j
public class GatewaySkillController {


    @Resource
    private GatewayService gatewayService;


    /**
     * 查询天气
     *
     * @param queryParam
     * @return
     */
    @ResponseBody
    @RequestMapping(value = "weatherByName")
    public SysResult<?> getWeatherByName(@RequestBody GatewayQueryParam queryParam) {
        log.info("getWeatherByName， param:【{}】", queryParam);
        String countyName = queryParam.getCountyName();
        if (StringUtils.isBlank(countyName)) {
            return SysResult.fail("请输入城市名称");
        }
        return gatewayService.getWeatherByName(queryParam);

    }

}
