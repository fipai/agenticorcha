package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.DigitalHumanI18n;

import java.util.List;

/**
 * 数字人多语言服务接口
 *
 * @author system
 */
public interface DigitalHumanI18nService {

    /**
     * 获取数字人所有语言版本
     *
     * @param humanId 数字人ID
     * @return 多语言数据列表
     */
    List<DigitalHumanI18n> getHumanI18nList(Long humanId);

    /**
     * 保存或更新多语言数据
     *
     * @param humanId 数字人ID
     * @param i18n    多语言数据
     * @return 成功/失败
     */
    boolean saveOrUpdateHumanI18n(Long humanId, DigitalHumanI18n i18n);

    /**
     * 删除多语言数据
     *
     * @param humanId     数字人ID
     * @param languageCode 语言代码
     * @return 成功/失败
     */
    boolean deleteHumanI18n(Long humanId, String languageCode);

    /**
     * 根据数字人ID和语言代码查询
     *
     * @param humanId     数字人ID
     * @param languageCode 语言代码
     * @return 多语言数据
     */
    DigitalHumanI18n getByHumanIdAndLanguage(Long humanId, String languageCode);
}

