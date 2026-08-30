package com.nxin.chatbot.llm.kimi.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.llm.kimi.service.KimiService;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionRequest;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * chat service Kimi Client 对话入口
 *
 * @author slj
 * @date 2024/06/06 13:33
 **/
@Slf4j
@RestController
@RequestMapping("/api/kimi/v1/")
public class KimiClientController extends BaseController {

    @Resource
    private KimiService kimiService;

    @PostMapping("chat/message")
    public SysResult<?> chatMessage(HttpServletRequest httpServletRequest, @RequestBody ChatCompletionRequest chatCompletionRequest) throws InterruptedException {
        return kimiService.chatMessage(chatCompletionRequest);
    }

    @PostMapping("file/upload")
    public SysResult<?> uploadFileToKimi(@RequestParam("file") MultipartFile file, String code) {
        UserVo userVo = getCasLoginUser();
        log.info("【kimi】用户:{}上传kimi文件:{},给数字人:{}", userVo, file.getOriginalFilename(), code);
        return kimiService.uploadFileToKimi(file, code);
    }

    @GetMapping("file/digital/{code}")
    public SysResult<?> getDigitalHumanKimiFile(@PathVariable("code") String code) {
        return kimiService.getHumanKimiFile(code);
    }
    @DeleteMapping("file/digital/{code}")
    public SysResult<?> deleteDigitalHumanKimiFile(@PathVariable("code") String code) {
        return kimiService.deleteDigitalHumanKimiFile(code);
    }
}
