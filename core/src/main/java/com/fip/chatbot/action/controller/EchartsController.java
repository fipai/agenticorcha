package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.service.echarts.EchartsService;
import com.nxin.chatbot.action.vo.EchartsParams;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;

/**
 * echarts
 *
 * @author wyy
 * @date 2024/04/25 10:43:01
 **/
@RestController
@RequestMapping("/api/echarts/v1/")
public class EchartsController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(EchartsController.class);

    @Resource
    private EchartsService echartsService;


    /**
     * 生成echarts 图
     *
     * @param echartsParams
     * @return
     */
    @ResponseBody
    @RequestMapping(value = "generate/chart")
    public SysResult<?> generateChart( @RequestBody EchartsParams echartsParams) {
        logger.info("echarts成图， param:【{}】", echartsParams);
        return echartsService.generateCharts(echartsParams);

    }

    /**
     * 生成echarts 图(区域面积)
     *
     * @param echartsParams
     * @return
     */
    @ResponseBody
    @RequestMapping(value = "generate/areaRegion/chart")
    public SysResult<?> generateAreaRegionChart(@RequestBody HashMap<String, Object> echartsParams) {
        logger.info("echarts成图， param:【{}】", echartsParams);
        return echartsService.generateAreaRegion(echartsParams);

    }

    /**
     * 生成echarts 图(关系即穿透)
     *
     * @param echartsParams
     * @return
     */
    @ResponseBody
    @RequestMapping(value = "generate/relation/chart")
    public SysResult<?> generateRelationChart(@RequestBody EchartsParams echartsParams) {
        logger.info("echarts relation成图， param:【{}】", echartsParams);
        return echartsService.generateRelationCharts(echartsParams);

    }


}
