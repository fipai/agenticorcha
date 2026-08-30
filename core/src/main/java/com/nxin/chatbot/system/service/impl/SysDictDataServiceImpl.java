package com.nxin.chatbot.system.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.system.dao.SysDictDataDao;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.service.SysDictDataService;
import com.nxin.chatbot.system.service.SysDictTypeService;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.List;

/**
 * 系统字典数据服务
 *
 * @author sunlingjun
 * @date 2021/09/24 21:11
 **/
@Service
@Slf4j
public class SysDictDataServiceImpl implements SysDictDataService {


    @Resource
    private SysDictDataDao sysDictDataDao;
    @Resource
    private RedisCache redisCache;
    @Resource
    @Lazy
    private SysDictTypeService sysDictTypeService;

    @Override
    public SysResult<?> selectPageDictDataList(SysDictData dictData) {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 0);
        jsonObject.put("list", Collections.emptyList());
        int amount = sysDictDataDao.selectTotalAmount(dictData);
        if (0 == amount) {
            return SysResult.success(jsonObject);
        }
        jsonObject.put("total", amount);
        jsonObject.put("list", sysDictDataDao.selectPageDictDataList(dictData));
        return SysResult.success(jsonObject);
    }

    @Override
    public List<SysDictData> selectExportDictDataList(SysDictData dictData) {
        return sysDictDataDao.selectDictDataList(dictData);
    }

    @Override
    public SysDictData selectDictDataByCode(Long code) {
        SysDictData dictInfoCacheByCode = getDictInfoCacheByCode(code);
        if (dictInfoCacheByCode != null) {
            return dictInfoCacheByCode;
        }
        SysDictData sysDictData = sysDictDataDao.selectByPrimaryKey(code);
        if (null == sysDictData) {
            sysDictData = new SysDictData();
        }
        setDictInfoCacheByCode(code, sysDictData);
        return sysDictData;
    }

    @Override
    public SysResult<?> updateDictData(SysDictData sysDictData) {
        SysDictData sysDictDataOfCheck = new SysDictData();
        // 字典类型不能更改
        sysDictDataOfCheck.setDictType(sysDictData.getDictType());
        sysDictDataOfCheck.setDictValue(sysDictData.getDictValue());
        SysDictData checkDict = sysDictDataDao.selectEntity(sysDictDataOfCheck);
        if (checkDict != null && !checkDict.getDictCode().equals(sysDictData.getDictCode())) {
            log.warn("同一个类型:【{}】下键值：【{}】不能重复", sysDictData.getDictType(), sysDictData.getDictValue());
            return SysResult.fail("同一个类型下键值不能重复！");
        }
        Long dictCode = sysDictData.getDictCode();
        if (null == dictCode){
            log.warn("根据code:【{}】查询字典数据为空", dictCode);
            return SysResult.fail("没找到该字典！");
        }
        sysDictDataDao.updateByPrimaryKeySelective(sysDictData);
        removeDictInfoCacheByCode(dictCode);
        sysDictTypeService.clearDataCacheWithTypeChange(sysDictData.getDictType());
        return SysResult.success();
    }

    @Override
    public SysResult<?> insertDictData(SysDictData sysDictData) {
        SysDictData sysDictDataOfCheck = new SysDictData();
        sysDictDataOfCheck.setDictType(sysDictData.getDictType());
        sysDictDataOfCheck.setDictValue(sysDictData.getDictValue());
        SysDictData checkDict = sysDictDataDao.selectEntity(sysDictDataOfCheck);
        if (checkDict != null) {
            log.warn("同一个类型:【{}】下键值：【{}】不能重复", sysDictData.getDictType(), sysDictData.getDictValue());
            return SysResult.fail("同一个类型下键值不能重复！");
        }
        sysDictDataDao.insertSelective(sysDictData);
        sysDictTypeService.clearDataCacheWithTypeChange(sysDictData.getDictType());
        return SysResult.success();
    }

    @Override
    public SysResult<?> deleteDictDataByCodes(Long[] codes) {
        if (null == codes || codes.length == 0) {
            return SysResult.fail("参数为空！");
        }
        sysDictDataDao.invalidate(codes);
        for (Long code : codes) {
            SysDictData selectByPrimaryKey = sysDictDataDao.selectByPrimaryKey(code);
            if (null != selectByPrimaryKey){
                removeDictInfoCacheByCode(code);
                sysDictTypeService.clearDataCacheWithTypeChange(selectByPrimaryKey.getDictType());
            }
        }
        return SysResult.success();
    }

    public SysDictData getDictInfoCacheByCode(long dictCode) {
        SysDictData objCache = redisCache.getCacheObject(getCacheKey(RedisConstants.DICT_DATA_INFO_BY_CODE_CACHE + dictCode));
        return objCache;
    }

    public void setDictInfoCacheByCode(Long dictCode, SysDictData sysDictData) {
        redisCache.setCacheObject(getCacheKey(RedisConstants.DICT_DATA_INFO_BY_CODE_CACHE + dictCode), sysDictData);
    }

    public void removeDictInfoCacheByCode(Long dictCode) {
        redisCache.deleteObject(getCacheKey(RedisConstants.DICT_DATA_INFO_BY_CODE_CACHE + dictCode));
    }


    /**
     * 设置cache key
     *
     * @param configKey 参数键
     * @return 缓存键key
     */
    public String getCacheKey(String configKey) {
        return RedisConstants.SYS_DICT_KEY + configKey;
    }
}
