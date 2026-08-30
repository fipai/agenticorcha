package com.nxin.chatbot.system.service.impl;

import com.nxin.chatbot.system.dao.PlatformInfoDao;
import com.nxin.chatbot.system.service.PlatformInfoService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;


/**
 * @Description: 平台相关
 * @Author: wenyongyuan
 * @Date: 2024/3/11
 **/
@Service
public class PlatformInfoServiceImpl implements PlatformInfoService {

    @Resource
    private PlatformInfoDao platformInfoDao;

    @Override
    public SysResult<?> selectAllPlatform() {
        return SysResult.success(platformInfoDao.selectAllPlatform(true));
    }
}
