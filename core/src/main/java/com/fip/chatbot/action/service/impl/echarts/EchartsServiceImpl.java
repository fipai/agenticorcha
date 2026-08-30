package com.nxin.chatbot.action.service.impl.echarts;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.EchartsTypeEnum;
import com.nxin.chatbot.action.service.echarts.EchartsService;
import com.nxin.chatbot.action.vo.EchartsParams;
import com.nxin.chatbot.common.utils.EchartsUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.echarts.RelationEchartsUtils;
import com.nxin.chatbot.echarts.service.EchartsExportService;
import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.Map;

/**
 * @Description: echarts service
 * @Author: wenyongyuan
 * @Date: 2024/4/24
 **/
@Slf4j
@Service
public class EchartsServiceImpl implements EchartsService {

    private static final Logger logger = LoggerFactory.getLogger(EchartsServiceImpl.class);


    @Resource
    private EchartsExportService echartsExportService;



    @Override
    public SysResult<?> generateCharts(EchartsParams echartsParams) {
        JSONObject data = echartsParams.getData();
        if (CollectionUtils.isEmpty(data)) {
            return SysResult.fail("参数为空！");
        }
        String type = echartsParams.getType();
        if (StringUtils.isBlank(type)){
            echartsParams.setType(EchartsTypeEnum.LINE.getType());
        }
        String imageUrl;
        try {
            JSONObject option;
            //1、构建option
            option = EchartsUtils.buildOption(echartsParams);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常" + e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject resultObj = new JSONObject();
        //3、组合结果
        resultObj.put("image_link", imageUrl);
        return SysResult.success(resultObj);
    }

    @Override
    public SysResult<?> generateAreaRegion(Map<String,Object> param) {
        if (CollectionUtils.isEmpty(param)){
            return SysResult.fail("参数为空！");
        }
        String imageUrl;
        try {
            JSONObject option;
            //1、构建option
            param.put("type", EchartsTypeEnum.AREA_REGION.getType());
            option = EchartsUtils.buildOption(param);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常" + e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject resultObj = new JSONObject();
        //3、组合结果
        resultObj.put("image_link", imageUrl);
        return SysResult.success(resultObj);
    }

    @Override
    public SysResult<?> generateRelationCharts(EchartsParams param) {
        JSONObject data = param.getData();
        if (null == data || data.isEmpty()) {
            throw new RuntimeException("数据为空！");
        }
        String imageUrl;
        try {
            JSONObject option = new JSONObject();
            //1、构建option
            param.setType(EchartsTypeEnum.RELATION.getType());
            JSONObject optionData = RelationEchartsUtils.handlerDataOfRelation(param);
            log.info("返回的optionData:{}", optionData);
            if (!ObjectUtils.isEmpty(optionData)) {
                // 3、 获取 template_option 补充数据
                option = RelationEchartsUtils.handleRelationOption(optionData);
            }
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            ConvertParams pictureInfo = RelationEchartsUtils.calculateWidthAndHeight(optionData, 1);
            logger.info("获取pictureInfo信息：【{}】", pictureInfo);
            //3、尺寸
            Integer width = pictureInfo.getWidth();
            Integer height = pictureInfo.getHeight();
            if (height != null && width != null) {
                convertParams.setWidth(width);
                convertParams.setHeight(height);
            }
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常" + e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject resultObj = new JSONObject();
        //3、组合结果
        resultObj.put("image_link", imageUrl);
        return SysResult.success(resultObj);
    }



}
