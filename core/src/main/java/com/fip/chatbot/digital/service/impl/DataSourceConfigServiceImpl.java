package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.utils.dataSource.DataSourceConfigClient;
import com.nxin.chatbot.digital.domain.arithmetic.DataSourceConfig;
import com.nxin.chatbot.digital.domain.arithmetic.DataSourceConfigParam;
import com.nxin.chatbot.digital.service.DataSourceConfigService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @Description: 数据源管理
 * @Author: wenyongyuan
 * @Date: 2025/7/25
 **/
@Service
@Slf4j
public class DataSourceConfigServiceImpl implements DataSourceConfigService {


    @Resource
    private DataSourceConfigClient dataSourceConfigClient;


    @Override
    public SysResult<?> addDataSourceConfig(DataSourceConfigParam param) {
        log.warn("添加数据源配置：{}", param);
        try {
            dataSourceConfigClient.addDataSourceConfig(param);
        } catch (RuntimeException e) {
           return SysResult.fail(e.getMessage());
        }
        return SysResult.success("添加数据源成功");
    }

    @Override
    public SysResult<?> updateDataSourceConfig(DataSourceConfigParam param) {
        log.warn("更新数据源配置：{}", param);
        try {
            dataSourceConfigClient.updateDataSourceConfig(param);
        } catch (RuntimeException e) {
            return SysResult.fail(e.getMessage());
        }
        return SysResult.success("更新数据源成功");
    }

    @Override
    public SysResult<?> deleteDataSourceConfig(Long id) {
        log.warn("删除数据源配置：{}", id);
        try {
            dataSourceConfigClient.deleteDataSourceConfig(id);
        } catch (RuntimeException e) {
            return SysResult.fail(e.getMessage());
        }
        return SysResult.success("删除数据源成功");
    }


    @Override
    public SysResult<?> queryDataSourceConfigList() {
        try {
            List<DataSourceConfig> dataSourceConfigList = dataSourceConfigClient.getDataSourceConfigList();
            return SysResult.success(dataSourceConfigList);
        } catch (RuntimeException e) {
            log.error("查询数据源配置失败：", e);
            return SysResult.fail(e.getMessage());
        }
    }
}
