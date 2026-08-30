package com.nxin.chatbot.es.controller;

import com.nxin.common.entity.SysResult;
import com.nxin.chatbot.common.base.BaseController;
import jakarta.annotation.Resource;

import com.nxin.chatbot.es.service.SysEsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;


/**
 * es 搜索集成
 *
 * @author sunlingjun
 * @date 2023-4-5
 */
@RestController
@RequestMapping("/api/es/v1/")
public class SysEsController extends BaseController {

    private static Logger logger = LoggerFactory.getLogger(SysEsController.class);

    @Resource
    private SysEsService sysEsService;

    @PostMapping("importExcel")
    public SysResult<?> importApplyForm(@RequestParam("file") MultipartFile file) {
        logger.info("start import...");
        try {
            return sysEsService.importDoc(file);
        } catch (Exception e) {
            logger.error("批量导入报名表", e);
            return SysResult.fail("批量导入报名表异常");
        }
    }

    @GetMapping("search")
    public SysResult<?> searchByKeyword(String keyword, Integer pageNum, Integer pageSize) {
        if (null == pageNum || pageNum == 0) {
            pageNum = 1;
        }
        if (null == pageSize || pageSize == 0) {
            pageSize = 10;
        }
        try {
            return sysEsService.searchByKeyword(keyword, pageNum, pageSize);
        } catch (Exception e) {
            logger.error("搜索失败", e);
            return SysResult.fail("搜索失败，稍后重试");
        }
    }
}
