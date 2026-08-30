package com.nxin.chatbot.system.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.ExcelUtils;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.service.SysDictDataService;
import com.nxin.chatbot.system.service.SysDictTypeService;
import com.nxin.chatbot.system.vo.DictTypeParams;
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
@RequestMapping("/api/system/v1/dict/data")
public class SysDictDataController extends BaseController {
    @Resource
    private SysDictDataService dictDataService;

    @Resource
    private SysDictTypeService dictTypeService;

    /**
     * 根据字典类型查询字典数据信息
     */
    @GetMapping(value = "/type/{dictType}")
    public SysResult<?> dictType(@PathVariable String dictType) {
        return SysResult.success(dictTypeService.selectDictDataByType(dictType));
    }

    /**
     * 根据字典类型查询字典数据信息
     */
    @PostMapping(value = "/type/list")
    public SysResult<?> getDictDataByDictTypeList(@RequestBody DictTypeParams dictType) {
        return dictTypeService.getDictDataByDictTypeList(dictType);
    }


    @GetMapping("/list")
    public SysResult<?> list(SysDictData dictData) {
        return dictDataService.selectPageDictDataList(dictData);
    }

    @RequestMapping("/export")
    public void export(SysDictData dictData, HttpServletResponse response) throws IOException {
        List<SysDictData> list = dictDataService.selectExportDictDataList(dictData);
        String title = "字典数据表"; //标题名
        String sheetName = "字典数据表"; //表名
        //需要导出的数据
        ExcelUtils.exportExcel(list, title, sheetName, SysDictData.class, String.valueOf(System.currentTimeMillis()), response);
    }
//

    /**
     * 查询字典数据详细
     */
    @GetMapping(value = "/{dictCode}")
    public SysResult<?> getInfo(@PathVariable Long dictCode) {
        return SysResult.success(dictDataService.selectDictDataByCode(dictCode));
    }


    /**
     * 新增字典类型
     */
    @PostMapping
    public SysResult<?> add(@Validated @RequestBody SysDictData dict) {
        Long loginUserBoId = getLoginUserBoId();
        dict.setCreateBy(loginUserBoId.toString());
        return dictDataService.insertDictData(dict);
    }

    /**
     * 修改保存字典类型
     */
    @PutMapping
    public SysResult<?> edit(@Validated @RequestBody SysDictData dict) {
        Long loginUserBoId = getLoginUserBoId();
        dict.setUpdateBy(String.valueOf(loginUserBoId));
        return dictDataService.updateDictData(dict);
    }

    /**
     * 删除字典类型
     */
    @DeleteMapping("/{dictCodes}")
    public SysResult<?> remove(@PathVariable Long[] dictCodes) {
        return dictDataService.deleteDictDataByCodes(dictCodes);
    }
}
