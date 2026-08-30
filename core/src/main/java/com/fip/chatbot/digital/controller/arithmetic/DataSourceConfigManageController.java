package com.fip.chatbot.digital.controller.arithmetic;

import com.fip.chatbot.common.base.BaseController;
import com.fip.chatbot.digital.domain.arithmetic.DataSourceConfigParam;
import com.fip.chatbot.digital.service.DataSourceConfigService;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author wenyongyuan
 */
@RestController
@Slf4j
@RequestMapping("/api/manage/v1/dataSource/config")
public class DataSourceConfigManageController extends BaseController {

    @Resource
    private DataSourceConfigService dataSourceConfigService;


    /**
     * 添加数据源配置
     * @param param
     * @return
     */
    @RequestMapping("/add")
    public SysResult<?> addDataSourceConfig(@RequestBody DataSourceConfigParam param) {
        log.info("DataSourceConfigManageController.addDataSourceConfig, param:{}", param);
        return dataSourceConfigService.addDataSourceConfig(param);
    }


    /**
     * 删除数据源配置
     * @param param
     * @return
     */
    @RequestMapping("/del")
    public SysResult<?> delDataSourceConfig(@RequestBody DataSourceConfigParam param) {
        log.info("DataSourceConfigManageController.delDataSourceConfig, param:{}", param);
        return dataSourceConfigService.deleteDataSourceConfig(param.getId());
    }


    /**
     * 更新数据源配置
     * @param param
     * @return
     */
    @RequestMapping("/update")
    public SysResult<?> updateDataSourceConfig(@RequestBody DataSourceConfigParam param) {
        log.info("DataSourceConfigManageController.updateDataSourceConfig, param:{}", param);
        return dataSourceConfigService.updateDataSourceConfig(param);
    }

    /**
     * 查询数据源配置
     * @param param
     * @return
     */
    @RequestMapping("/allList")
    public SysResult<?> queryDataSourceConfig(@RequestBody DataSourceConfigParam param) {
        log.info("DataSourceConfigManageController.queryDataSourceConfig, param:{}", param);
        return dataSourceConfigService.queryDataSourceConfigList();
    }


}
