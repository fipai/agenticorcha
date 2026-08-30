package com.nxin.chatbot.system.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.ExcelUtils;
import com.nxin.chatbot.system.domain.SysDictType;
import com.nxin.chatbot.system.service.SysDictTypeService;
import com.nxin.common.entity.SysResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;


/**
 * 数据字典信息
 *
 * @author sunlingjun
 * @date 2022-06-30
 */
@RestController
@RequestMapping("/api/system/v1/dict/type")
public class SysDictTypeController extends BaseController {
    @Resource
    private SysDictTypeService dictTypeService;

    @GetMapping("/list")
    public SysResult<?> list(SysDictType dictType) {
        return dictTypeService.selectPageDictTypeList(dictType);
    }


    /**
     * 查询字典类型详细
     */
    @GetMapping(value = "/{dictId}")
    public SysResult<?> getAdminInfo(@PathVariable Long dictId) {
        return SysResult.success(dictTypeService.selectDictTypeById(dictId));
    }

    /**
     * 新增字典类型
     */
    @PostMapping
    public SysResult<?> add(@Validated @RequestBody SysDictType dict) {
        Long loginUserBoId = getLoginUserBoId();
        dict.setCreateBy(loginUserBoId.toString());
        dict.setUpdateBy(loginUserBoId.toString());
        return dictTypeService.insertDictType(dict);
    }

    /**
     * 修改字典类型
     */
    @PutMapping
    public SysResult<?> edit(@Validated @RequestBody SysDictType dict) {
        Long loginUserBoId = getLoginUserBoId();
        dict.setUpdateBy(loginUserBoId.toString());
        return dictTypeService.updateDictType(dict);
    }

    /**
     * 删除字典类型
     */
    @DeleteMapping("/{dictIds}")
    public SysResult<?> remove(@PathVariable Long[] dictIds) {
        return dictTypeService.deleteDictTypeByIds(dictIds);
    }


    /**
     * 清空缓存
     */
    @DeleteMapping("/clearCache")
    public SysResult<?> clearCache() {
        dictTypeService.clearCache();
        return SysResult.success();
    }

    /**
     * 获取字典选择框列表
     */
    @GetMapping("/optionselect")
    public SysResult<?> optionSelect() {
        List<SysDictType> dictTypes = dictTypeService.selectDictTypeAll();
        return SysResult.success(dictTypes);
    }

    @RequestMapping("/export")
    public void export(SysDictType dictType, HttpServletResponse response) throws IOException {
        List<SysDictType> list = dictTypeService.selectExportDictDataList(dictType);
        String title = "字典数据表"; //标题名
        String sheetName = "字典数据表"; //表名
        //需要导出的数据
        ExcelUtils.exportExcel(list, title, sheetName, SysDictType.class, String.valueOf(System.currentTimeMillis()), response);
    }

}
