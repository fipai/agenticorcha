package com.nxin.chatbot.echarts.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.EchartsExport;
import com.nxin.chatbot.common.properties.NxinUploadClient;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.echarts.service.EchartsExportService;
import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import jakarta.annotation.Resource;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * echarts 服务端组件成图输出服务
 *
 * @author slj
 * @date 2023/12/06 14:13
 **/
@Service
public class EchartsExportServiceImpl implements EchartsExportService {

    private static final Logger logger = LoggerFactory.getLogger(EchartsExportServiceImpl.class);


    @Resource
    public EchartsExport echartsExport;

    @Resource
    public NxinUploadClient nxinUploadClient;

    /**
     * 1、echarts生成图片接口
     * v1 2023-12-18
     * 默认生成 800*450 png图片
     * 核心参数 option 与echarts v5.4.3 一致
     * @param convertParams 参数
     * @return url
     */
    @Override
    public String echartsConvert(ConvertParams convertParams) {
        logger.info("请求参数:[{}]", convertParams);
        //1、 参数校验
        checkConvertParams(convertParams);
        String base64 = "";
        try {
            String response = HttpClientService.doPostJson(echartsExport.getUrl(),null,JSONObject.toJSONString(convertParams));
            if (null != response) {
                JSONObject res = JSON.parseObject(response);
                int code = res.getIntValue(Constants.CODE);
                if (200 == code) {
                    logger.info("图片生成-成功！");
                    base64 = res.getString(Constants.DATA);
                }
                else {
                    logger.error("【图片生成异常】res=【{}】", res.toJSONString());
                }
            } else {
                logger.error("【图片生成异常】返回结果response=【{}】", response);
            }

        } catch (RuntimeException e) {
            logger.error("【图片生成服务调用异常】异常信息：{}", e.getMessage());
        }
//        logger.info("图片：{}", base64);
        if (StringUtils.isEmpty(base64)) {
            return base64;
        }
        else {
            return nxinUploadClient.uploadBase64Image(base64, convertParams.getPrefix());
        }

    }

    public void checkConvertParams(ConvertParams convertParams) {
        //1、参数判断 option
        if (ObjectUtils.isEmpty(convertParams.getOption())) {
            throw new IllegalArgumentException("option 参数异常不能为空");
        }
    }




    public File getFileFromBase64(String base) {
        String base64Pic = base;
        File file = null;
        Map<String, Object> resultMap = new HashMap<>();
        if (base64Pic == null) { // 图像数据为空
            resultMap.put("resultCode", 0);
            resultMap.put("msg", "图片为空");
        } else {
            String baseValue = base64Pic.replaceAll(" ", "+");//前台在用Ajax传base64值的时候会把base64中的+换成空格，所以需要替换回来。
            byte[] b = Base64.getDecoder().decode(baseValue.replace("data:image/png;base64,", ""));//去除base64中无用的部分
//            base64Pic = base64Pic.replace("base64,", "");
            SimpleDateFormat df2 = new SimpleDateFormat("yyyy-MM-dd");
            String nowDate = df2.format(new Date());
            String imgFilePath = "f:\\" + nowDate + "\\" + System.currentTimeMillis();
            File file1 = new File(imgFilePath);
            //判断文件路径下的文件夹是否存在，不存在则创建
            if (!file1.exists() && !file1.isDirectory()) {
                file1.mkdirs();
            }
            try {
                for (int i = 0; i < b.length; ++i) {
                    if (b[i] < 0) {// 调整异常数据
                        b[i] += (byte) 256;
                    }
                }
                file = new File(imgFilePath + "\\" + System.currentTimeMillis()+".png");
                // 如果要返回file文件这边return就可以了,存到临时文件中
                OutputStream out = new FileOutputStream(file.getPath());
                out.write(b);
                out.flush();
                out.close();
            } catch (Exception e) {
                resultMap.put("resultCode", 0);
                resultMap.put("msg", "存储异常");
            }

        }
        return file;
    }





}
