package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.dao.DigitalHumanI18nDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanI18n;
import com.nxin.chatbot.digital.service.DigitalHumanI18nService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 数字人多语言服务实现类
 *
 * @author system
 */
@Service
@Slf4j
public class DigitalHumanI18nServiceImpl implements DigitalHumanI18nService {

    @Resource
    private DigitalHumanI18nDao digitalHumanI18nDao;

    @Resource
    private DigitalHumanDao digitalHumanDao;

    @Resource
    private RedisCache redisCache;

    @Override
    public List<DigitalHumanI18n> getHumanI18nList(Long humanId) {
        return digitalHumanI18nDao.selectByHumanId(humanId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveOrUpdateHumanI18n(Long humanId, DigitalHumanI18n i18n) {
        // 设置数字人ID
        i18n.setHumanId(humanId);

        // 检查是否已存在
        DigitalHumanI18n existing = digitalHumanI18nDao.selectByHumanIdAndLanguage(
                humanId, i18n.getLanguageCode());

        if (existing != null) {
            // 更新现有记录
            i18n.setId(existing.getId());
            int result = digitalHumanI18nDao.updateByPrimaryKeySelective(i18n);
            if (result >= 0) {
                clearHumanI18nCache(humanId);
                log.info("更新数字人多语言数据成功: humanId={}, languageCode={}", humanId, i18n.getLanguageCode());
                return true;
            }
        } else {
            // 插入新记录
            int result = digitalHumanI18nDao.insertSelective(i18n);
            if (result > 0) {
                clearHumanI18nCache(humanId);
                log.info("新增数字人多语言数据成功: humanId={}, languageCode={}", humanId, i18n.getLanguageCode());
                return true;
            }
        }

        log.error("保存数字人多语言数据失败: humanId={}, languageCode={}", humanId, i18n.getLanguageCode());
        return false;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteHumanI18n(Long humanId, String languageCode) {
        DigitalHumanI18n i18n = digitalHumanI18nDao.selectByHumanIdAndLanguage(humanId, languageCode);
        if (i18n != null) {
            int result = digitalHumanI18nDao.deleteByPrimaryKey(i18n.getId());
            if (result > 0) {
                clearHumanI18nCache(humanId);
                log.info("删除数字人多语言数据成功: humanId={}, languageCode={}", humanId, languageCode);
                return true;
            }
        }
        log.warn("删除数字人多语言数据失败，记录不存在: humanId={}, languageCode={}", humanId, languageCode);
        return false;
    }

    @Override
    public DigitalHumanI18n getByHumanIdAndLanguage(Long humanId, String languageCode) {
        return digitalHumanI18nDao.selectByHumanIdAndLanguage(humanId, languageCode);
    }

    /**
     * 清除数字人多语言缓存
     *
     * @param humanId 数字人ID
     */
    private void clearHumanI18nCache(Long humanId) {
        // 清除该数字人的所有语言缓存
        // 由于RedisCache没有通配符删除方法，这里清除基础缓存，让下次查询时重新加载
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human != null && StringUtils.isNotBlank(human.getCode())) {
            String baseCacheKey = RedisConstants.HUMAN_CODE_CACHE + human.getCode();
            redisCache.deleteObject(baseCacheKey);
        }
    }
}

