package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.cache.CommandCacheService;
import com.nxin.chatbot.digital.dao.DigitalHumanAffiliateDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanAffiliate;
import com.nxin.chatbot.digital.service.DigitalHumanAffiliateService;
import com.nxin.chatbot.digital.vo.DigitalHumanAffiliateVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class DigitalHumanAffiliateServiceImpl implements DigitalHumanAffiliateService {

    @Resource
    private DigitalHumanAffiliateDao digitalHumanAffiliateDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private RedisCache redisCache;
    @Resource
    private CommandCacheService commandCacheService;
    /**
     * 1、获取附属数字人列表
     *
     * @param code 数字人编号
     * @return SysResult
     */
    @Override
    public SysResult<?> getDigitalHumanAffiliateList(String code) {
        List<DigitalHumanAffiliate>  list = redisCache.getCacheObject(RedisConstants.getAffiliateKey(code));
        if (null == list) {
            list = updateDigitalHumanAffiliateCatch(code);
        }
        return SysResult.success(list);
    }

    /**
     * 2、新增附属数字人关系
     *
     * @param code           数字人编号
     * @param affiliateCodes affiliateCodes
     * @param userVo         userVo
     * @return SysResult
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addAffiliateDigitalHuman(String code, List<String> affiliateCodes, UserVo userVo) {
        // 清除卡片缓存
        DigitalHuman digitalHumanByCode = digitalHumanDao.getDigitalHumanByCode(code);
        if (null  == digitalHumanByCode) {
            log.warn("数字人不存在，code:{}", code);
            return SysResult.fail("数字人不存在");
        }
        //1、组合数据
        List<DigitalHumanAffiliate> digitalHumanAffiliates = new ArrayList<>(affiliateCodes.size());
        for (String affiliateCode : affiliateCodes) {
            DigitalHumanAffiliate item = new DigitalHumanAffiliate();
            item.setHumanCode(code);
            item.setAffiliateCode(affiliateCode);
            item.setCreateBy(Long.parseLong(userVo.getBoId()));
            item.setCreateName(StringUtils.isEmpty(userVo.getShowName()) ? "" : userVo.getShowName());
            item.setSort(null == item.getSort() ? 1 : item.getSort());
            digitalHumanAffiliates.add(item);
        }
        //2、新增
        int num = digitalHumanAffiliateDao.insertBatchSelective(digitalHumanAffiliates);
        if (num > 0) {
            //3、变更缓存
            updateDigitalHumanAffiliateCatch(code);
        }
        // 附属数字人卡片缓存
        commandCacheService.deleteCacheByAffiliate(code);
        //4、返回
        return SysResult.success("新增附属数字人成功");
    }

    private List<DigitalHumanAffiliate> updateDigitalHumanAffiliateCatch(String code) {
        log.info("更新附属数字人缓存，code:{}", code);
        List<DigitalHumanAffiliate> list = digitalHumanAffiliateDao.getDigitalHumanAffiliateListByHumanCode(code);
        redisCache.setCacheObject(RedisConstants.getAffiliateKey(code), list, 7, TimeUnit.DAYS);
        return list;
    }

    /**
     * 3、管理：编辑附属数字人排序
     *
     * @param digitalHumanAffiliate 关系参数
     * @return 数字人
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateDigitalHumanAffiliate(DigitalHumanAffiliate digitalHumanAffiliate) {
        //1、校验参数
        if (null == digitalHumanAffiliate.getId() || null == digitalHumanAffiliate.getSort()) {
            return SysResult.fail("参数错误： id || sort 不能为空");
        }
        //2、校验数据是否存在
        DigitalHumanAffiliate digitalHumanAffiliateExist = digitalHumanAffiliateDao.selectByPrimaryKey(digitalHumanAffiliate.getId());
        if (null == digitalHumanAffiliateExist) {
            return SysResult.fail("数据不存在");
        }
        //3、更新
        int num = digitalHumanAffiliateDao.updateByPrimaryKeySelective(digitalHumanAffiliate);
        if (num >= 0) {
            updateDigitalHumanAffiliateCatch(digitalHumanAffiliateExist.getHumanCode());
        }
        // 附属数字人卡片缓存
        commandCacheService.deleteCacheByAffiliate(digitalHumanAffiliateExist.getHumanCode());
        return SysResult.success("编辑附属数字人排序成功");
    }

    /**
     * 4、管理：删除附属数字人接口
     *
     * @param code   数字人code
     * @param ids    附属数字人关系id 列表
     * @param userVo userVo
     * @return 数字人
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteDigitalHumanAffiliate(String code, List<Long> ids, UserVo userVo) {
        log.info("删除{}附属数字人接口，boId:{},userName:{},ids:{}", code, userVo.getBoId(), userVo.getShowName(), ids);
        //1、校验参数
        if (null == ids || ids.isEmpty()) {
            return SysResult.fail("参数错误： ids 不能为空");
        }
        //2、校验数据是否存在
        List<Long> idsExist = digitalHumanAffiliateDao.getDigitalHumanAffiliateListByHumanCodeAndIds(code, ids);
        if (null == idsExist || idsExist.isEmpty()) {
            return SysResult.fail("要删除的附属关系数据不存在");
        }
        //3、删除真正存在的关系
        int num = digitalHumanAffiliateDao.deleteBatchByIds(idsExist);
        // 附属数字人卡片缓存
        commandCacheService.deleteCacheByAffiliate(code);
        if (num >= 0) {
            //4、变更缓存
            updateDigitalHumanAffiliateCatch(code);
            return SysResult.success("删除附属关系数据成功");
        }
        return SysResult.fail("删除附属关系数据失败");
    }

    /**
     * 5、管理：获取可用数字人接口：返回绑定状态
     *
     * @param code code
     * @param name name
     * @return 数字人列表
     */
    @Override
    public List<DigitalHumanAffiliateVo> getDigitalHumanListForAffiliate(String code, String name) {
        //1、获取所有数字人
        List<DigitalHumanAffiliateVo> res = new ArrayList<>();
        DigitalHuman digitalHuman = new DigitalHuman();
        digitalHuman.setName(name);
        List<DigitalHuman> list = digitalHumanDao.getDigitalHumanAll(digitalHuman);
        if (!list.isEmpty()) {
            //2、获取附属数字人列表
            List<DigitalHumanAffiliate> affiliates = digitalHumanAffiliateDao.getDigitalHumanAffiliateListByHumanCode(code);
            HashMap<String, String> map = new HashMap<>();
            if (!affiliates.isEmpty()) {
                //3、处理数据
                affiliates.forEach(item-> map.put(item.getAffiliateCode(), "1"));
            }
            LinkedHashMap<String,List<DigitalHuman>>  businessMap = new LinkedHashMap<>();
            for (DigitalHuman item : list) {
                //排除自己
                if (item.getCode().equals(code)) {
                    continue;
                }
                item.setDisabled(map.containsKey(item.getCode()));
                if (businessMap.containsKey(item.getBusinessType())) {
                    businessMap.get(item.getBusinessType()).add(item);
                } else {
                    List<DigitalHuman> list1 = new ArrayList<>();
                    list1.add(item);
                    businessMap.put(item.getBusinessType(), list1);
                }
            }
            if (!businessMap.isEmpty()) {
                businessMap.forEach((k, v) -> res.add(new DigitalHumanAffiliateVo(k,v)));
            }
        }

        return res;
    }
}
