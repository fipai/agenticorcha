package com.nxin.chatbot.digital.service;

import java.text.ParseException;

/**
 * @Description: 元数据技能服务
 * @Author: wenyongyuan
 * @Date: 2025/12/8
 **/
public interface MetabaseSkillService {



    /**
     * 删除所有数字人绑定的metabase信息(数据中台刷新缓存用)
     */
    void deleteMetabaseSkillsApiAllCache() throws ParseException;

}
