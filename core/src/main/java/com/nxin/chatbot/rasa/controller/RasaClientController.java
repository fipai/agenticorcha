package com.nxin.chatbot.rasa.controller;

import com.nxin.chatbot.common.base.BaseController;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import jakarta.servlet.http.HttpServletRequest;

/**
 * chat service Rasa Client 对话入口
 *
 * @author slj
 * @date 2023/06/27 13:18
 **/
@Controller
@RequestMapping("/chat/")
public class RasaClientController extends BaseController {



    @GetMapping("rasa")
    public ModelAndView chatRasa(HttpServletRequest httpServletRequest,  ModelMap modelMap) {
        httpServletRequest.setAttribute("key","这是一个Rasa对话页面");
        Long boId = getLoginUserBoId(httpServletRequest);
        modelMap.put("boId",boId);
        return new ModelAndView( "rasa_index",modelMap);
    }

}
