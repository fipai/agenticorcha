package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.arithmetic.DataSourceConfigParam;
import com.nxin.common.entity.SysResult;


public interface DataSourceConfigService {


    /**
     * 添加数据源配置
     * @param param
     * @return
     */
    SysResult<?> addDataSourceConfig(DataSourceConfigParam param);

    /**
     * 更新数据源配置
     * @param param
     * @return
     */
    SysResult<?> updateDataSourceConfig(DataSourceConfigParam param);

    /**
     * 删除数据源配置
     * @param id
     * @return
     */
    SysResult<?> deleteDataSourceConfig(Long id);

    /**
     * 查询数据源配置列表
     * @return
     */
    SysResult<?> queryDataSourceConfigList();
}
