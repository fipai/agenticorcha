package com.nxin.chatbot.system.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.dao.SysDictDataDao;
import com.nxin.chatbot.system.dao.SysDictTypeDao;
import com.nxin.chatbot.system.domain.SysDictType;
import com.nxin.chatbot.system.service.SysDictTypeService;
import com.nxin.chatbot.system.vo.DictTypeParams;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * 字典类型服务
 *
 * @author sunlingjun
 * @date 2021/09/26 19:26
 **/
@Service
@Slf4j
public class SysDictTypeServiceImpl implements SysDictTypeService {

    @Resource
    private SysDictTypeDao dictTypeMapper;
    @Resource
    private SysDictDataDao dictDataMapper;
    @Resource
    private RedisService redisService;
    @Resource
    private RedisCache redisCache;


    @Override
    public SysResult<?> selectPageDictTypeList(SysDictType dictType) {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 0);
        jsonObject.put("list", Collections.emptyList());
        int amount = dictTypeMapper.selectDictTypeAmount(dictType);
        if (0 == amount) {
            return SysResult.success(jsonObject);
        }
        jsonObject.put("total", amount);
        jsonObject.put("list", dictTypeMapper.selectPageDictTypeList(dictType));
        return SysResult.success(jsonObject);
    }

    @Override
    public SysDictType selectDictTypeById(Long id) {
        SysDictType dicTypeInfoCacheById = getDicTypeInfoCacheById(id);
        if (dicTypeInfoCacheById != null) {
            return dicTypeInfoCacheById;
        }
        SysDictType sysDictType = dictTypeMapper.selectByPrimaryKey(id);
        redisCache.setCacheObject(getCacheKey(RedisConstants.DICT_TYPE_INFO_BY_ID_CACHE + id), sysDictType);
        return sysDictType;
    }

    @Override
    public List<SysDictType> selectDictTypeAll() {
        return dictTypeMapper.selectDictTypeAll();
    }

    @Override
    public SysDictType selectEntity(SysDictType sysDictType) {
        return dictTypeMapper.selectEntity(sysDictType);
    }


    @Override
    public SysResult<?> insertDictType(SysDictType sysDictType) {
        String dictType = sysDictType.getDictType();
        SysDictType typeQuery = new SysDictType();
        typeQuery.setDictType(dictType);
        SysDictType sysDictTypeOfCheck = dictTypeMapper.selectEntity(typeQuery);
        if (null != sysDictTypeOfCheck) {
            log.warn("字典类型：【{}】重复！", dictType);
            return SysResult.fail("字典类型重复！");
        }
        dictTypeMapper.insertSelective(sysDictType);
        return SysResult.success();
    }

    @Override
    public SysResult<?> updateDictType(SysDictType sysDictType) {
        String dictType = sysDictType.getDictType();
        SysDictType typeQuery = new SysDictType();
        typeQuery.setDictType(dictType);
        SysDictType sysDictTypeOfCheck = dictTypeMapper.selectEntity(typeQuery);
        if (null != sysDictTypeOfCheck && !sysDictType.getDictId().equals(sysDictTypeOfCheck.getDictId())) {
            log.warn("字典类型：【{}】重复！", dictType);
            return SysResult.fail("字典类型重复！");
        }
        Long dictId = sysDictType.getDictId();
        if (null == dictId){
            log.warn("不存在词字典类型，id:【{}】", dictId);
            return SysResult.fail("该类型不存在！");
        }
        dictTypeMapper.updateByPrimaryKeySelective(sysDictType);
        clearCacheWithTypeChange(dictId);
        return SysResult.success();
    }

    @Override
    public SysResult<?> deleteDictTypeByIds(Long[] ids) {
        if (null == ids || ids.length == 0) {
            return SysResult.fail("参数为空！");
        }
        for (Long id : ids) {
            List<SysDictData> sysDictData = dictDataMapper.selectDictDataByTypeId(id, true);
            if (!CollectionUtils.isEmpty(sysDictData)) {
                String errMsg = String.format("字典类型id:%s下存在未删除的字典数据，不能删除！", id);
                log.warn(errMsg);
                return SysResult.fail(errMsg);
            }
        }
        dictTypeMapper.invalidate(ids);
        for (Long id : ids) {
            clearCacheWithTypeChange(id);
        }
        return SysResult.success();
    }

    @Override
    public List<SysDictType> selectExportDictDataList(SysDictType sysDictType) {
        return dictTypeMapper.selectList(sysDictType);
    }


    /**
     * 根据字典类型查询字典数据
     *
     * @param dictType 字典类型
     * @return 字典数据集合信息
     */
    @Override
    public List<SysDictData> selectDictDataByType(String dictType) {
        List<SysDictData> dictData = getDictListCacheByType(dictType);
        if (StringUtils.isNotEmpty(dictData)) {
            return dictData;
        }
        dictData = dictDataMapper.selectDictDataByType(dictType);
        if (StringUtils.isNotEmpty(dictData)) {
            setDictCache(dictType, dictData);
        }
        return dictData;
    }


    /**
     * 根据多字典类型查询字典数据
     *
     * @param param 字典类型
     * @return 字典数据集合信息
     */
    @Override
    public SysResult<?> getDictDataByDictTypeList(DictTypeParams param) {
        List<String> dictType = param.getDictType();
        if (null == dictType || dictType.isEmpty()) {
            return SysResult.fail("字典类型参数不能为空");
        }
        HashMap<String, List<SysDictData>> result = new HashMap<>(dictType.size());
        for (String type : dictType) {
            List<SysDictData> sysDictData = selectDictDataByType(type);
            result.put(type, sysDictData);
        }
        return SysResult.success(result);
    }

    /**
     * 清理所有字典缓存
     */
    @Override
    public void clearCache() {
        redisService.removePattern(RedisConstants.SYS_DICT_KEY + "*");
    }

    public List<SysDictData> getDictListCacheByType(String dictType) {
        JSONArray arrayCache = redisCache.getCacheObject(getCacheKey(RedisConstants.DICT_DATA_LIST_BY_TYPE_CACHE + dictType));
        if (StringUtils.isNotNull(arrayCache)) {
            return arrayCache.toList(SysDictData.class);
        }
        return null;
    }


    /**
     * 通过id获取类型详情
     * @param typeId 字典类型id
     * @return 字典类型详情
     */
    public SysDictType getDicTypeInfoCacheById(long typeId) {
        return redisCache.getCacheObject(getCacheKey(RedisConstants.DICT_TYPE_INFO_BY_ID_CACHE + typeId));
    }

    public void setDictCache(String dictType, List<SysDictData> dictData) {
        redisCache.setCacheObject(getCacheKey(RedisConstants.DICT_DATA_LIST_BY_TYPE_CACHE + dictType), dictData);
    }

    @Override
    public void clearCacheWithTypeChange(Long typeId){
        redisCache.deleteObject(getCacheKey(RedisConstants.DICT_TYPE_INFO_BY_ID_CACHE + typeId));
    }

    @Override
    public void clearDataCacheWithTypeChange(String dictType){
        redisCache.deleteObject(getCacheKey(RedisConstants.DICT_DATA_LIST_BY_TYPE_CACHE + dictType));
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
