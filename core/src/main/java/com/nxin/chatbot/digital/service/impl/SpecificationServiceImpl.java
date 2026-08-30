package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.dao.SpecificationInfoDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SpecificationInfo;
import com.nxin.chatbot.digital.service.SpecificationService;
import com.nxin.chatbot.digital.vo.ManageSpecificationParam;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;

/**
 * @Description: 指令service
 * @Author: wenyongyuan
 * @Date: 2023/8/14
 **/
@Service
@Slf4j
public class SpecificationServiceImpl implements SpecificationService {

    @Resource
    private SpecificationInfoDao infoDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;


    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> add(Long userId, String userName, SpecificationInfo info) {
        info.setCreateBy(userId);
        info.setCreateName(userName);
        info.setUpdateBy(userId);
        info.setUpdateName(userName);
        SpecificationInfo specificationInfo = infoDao.selectByName(info.getName());
        if (specificationInfo!=null){
            return SysResult.fail("名称不能重复！");
        }
        infoDao.insertSelective(info);
        return SysResult.success();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> update(Long userId, String userName, SpecificationInfo info) {
        info.setUpdateBy(userId);
        info.setUpdateName(userName);
        SpecificationInfo specificationInfo = infoDao.selectByPrimaryKey(info.getId());
        if (null == specificationInfo) {
            log.warn("版本：【{}】不存在！", info.getId());
            return SysResult.fail("版本不存在！");
        }
        specificationInfo = infoDao.selectByName(info.getName());
        if (specificationInfo!=null && !info.getId().equals(specificationInfo.getId())){
            return SysResult.fail("名称不能重复！");
        }
        infoDao.updateByPrimaryKeySelective(info);
        return SysResult.success();
    }

    @Override
    public SysResult<?> delete(Long userId, Long infoId) {
        SpecificationInfo specificationInfo = infoDao.selectByPrimaryKey(infoId);
        if (null == specificationInfo) {
            log.warn("版本：【{}】不存在！", infoId);
            return SysResult.fail("版本不存在！");
        }
        List<DigitalHuman> humanList = digitalHumanDao.selectListBySpecificationId(infoId);
        if (!CollectionUtils.isEmpty(humanList)){
            String join = String.join(",",humanList.stream().map(DigitalHuman::getId).toList().toString());
            String msg = String.format("已绑定数字人%s，请先解除绑定！", join);
            return SysResult.fail(msg);
        }
        infoDao.invalid(infoId);
        return SysResult.success("删除成功！");
    }

    @Override
    public SysResult<?> selectPageList(Long userId, ManageSpecificationParam infoParam) {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 0);
        jsonObject.put("list", Collections.emptyList());
        int amount = infoDao.selectAmount(infoParam);
        if (amount < 1) {
            return SysResult.success(jsonObject);
        }
        jsonObject.put("total", amount);
        jsonObject.put("list", infoDao.selectPageList(infoParam));
        return SysResult.success(jsonObject);
    }


}
