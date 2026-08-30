package com.nxin.chatbot.digital.service.impl;

import static com.nxin.chatbot.common.constants.ConstantConfig.EXEC_SCRIPT_URL;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.FdrnAlgorithmMapper;
import com.nxin.chatbot.digital.dao.FdrnAlgorithmResultMapper;
import com.nxin.chatbot.digital.domain.FdrnAlgorithm;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmQuery;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmResult;
import com.nxin.chatbot.digital.service.FdrnAlgorithmService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * @author jinxl
 */
@Service
@Slf4j
public class FdrnAlgorithmServiceImpl implements FdrnAlgorithmService {

    @Resource
    private FdrnAlgorithmResultMapper fdrnAlgorithmResultMapper;
    @Resource
    private FdrnAlgorithmMapper fdrnAlgorithmMapper;

    // 查询列表
    @Override
    public SysResult<?> queryList(FdrnAlgorithmQuery query) {
        // 查询总数：
        int total = fdrnAlgorithmMapper.selectCount(query);
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 0);
        jsonObject.put("list", Collections.emptyList());
        if (total == 0) {
            return SysResult.success(jsonObject);
        }
        List<FdrnAlgorithm> fdrnAlgorithms = fdrnAlgorithmMapper.selectList(query);
        jsonObject.put("list", fdrnAlgorithms);
        return SysResult.success(jsonObject);
    }

    @Override
    public SysResult<?> queryDetail(Long id) {
        FdrnAlgorithm fdrnAlgorithm = fdrnAlgorithmMapper.selectByPrimaryKey(id);
        // 查询执行结果最新的一条
        FdrnAlgorithmResult fdrnAlgorithmResult = fdrnAlgorithmResultMapper.selectLatestByFdrnAlgorithmId(
            id);
        fdrnAlgorithm.setFdrnAlgorithmResult(fdrnAlgorithmResult);
        return SysResult.success(fdrnAlgorithm);
    }

    /**
     * 增加查询执行结果接口
     */
    @Override
    public SysResult<?> queryExecuteResult(Long id) {
        try {
            // 查询执行结果最新的一条
            FdrnAlgorithmResult fdrnAlgorithmResult = fdrnAlgorithmResultMapper.selectLatestByFdrnAlgorithmId(
                id);
            String resultStr = OkHttpClientManager.getRequest(EXEC_SCRIPT_URL + "/result/" +fdrnAlgorithmResult.getResult(),
                null, 6000);
            log.info("查询脚本执行结果：{}", resultStr);
            JSONObject jsonObject = JSONObject.parseObject(resultStr);
            Integer code = jsonObject.getInteger("code");
            if (code.equals(-1)) {
                fdrnAlgorithmResult.setResult("执行中");
            } else if (code.equals(0)) {
                fdrnAlgorithmResult.setResult("执行成功");
            } else {
                fdrnAlgorithmResult.setResult(jsonObject.getString("error"));
            }
            return SysResult.success(fdrnAlgorithmResult);
        } catch (Exception e) {
            log.error("查询脚本执行结果失败", e);
            return SysResult.fail("查询脚本执行结果失败");
        }
    }


    /**
     * 更新脚本
     *
     * @param fdrnAlgorithm 脚本信息
     */
    @Override
    public SysResult<?> updateScript(FdrnAlgorithm fdrnAlgorithm) {
        log.info("更新脚本：{}", fdrnAlgorithm);
        fdrnAlgorithmMapper.updateByPrimaryKeySelective(fdrnAlgorithm);
        return SysResult.success(fdrnAlgorithm);
    }

    @Override
    public SysResult<?> execute(FdrnAlgorithm fdrnAlgorithm) {
        // 查询
        FdrnAlgorithm fdrnAlgorithmDb = fdrnAlgorithmMapper.selectByPrimaryKey(
            fdrnAlgorithm.getId());
        if (fdrnAlgorithmDb == null) {
            return SysResult.fail("脚本不存在");
        }
        // 生成批次号，出入结果表
        FdrnAlgorithmResult fdrnAlgorithmResult = new FdrnAlgorithmResult();
        fdrnAlgorithmResult.setFdrnAlgorithmId(fdrnAlgorithm.getId());
        long batchNo = System.currentTimeMillis();
        // 分两步：提交脚本
        Map<String, String> params = new HashMap<>();
        params.put("id", fdrnAlgorithmDb.getId().toString());
        params.put("script", fdrnAlgorithmDb.getScriptInfo());
        params.put("batchNo", batchNo + "");
        params.put("tagName", fdrnAlgorithmDb.getTagName());
        params.put("name", fdrnAlgorithmDb.getTitle());
        params.put("dependency", "依赖,采用requirement.txt格式描述,sqlmodel=0.0.24\\npydantic");
        try {
            log.info("提交脚本：{}", params);
            String resultStr = OkHttpClientManager.postRequest(EXEC_SCRIPT_URL + "/script", JSONObject.toJSONString(params),
                null, 6000);
            log.info("提交脚本结果：{}", resultStr);
            JSONObject jsonObject = JSONObject.parseObject(resultStr);
            if (jsonObject.getInteger("code") != 0) {
                return SysResult.fail(jsonObject.getString("message"));
            } else {
                fdrnAlgorithmResult.setResult(jsonObject.getString("data"));
                fdrnAlgorithmResult.setFdrnAlgorithmVersions(batchNo + "");
                fdrnAlgorithmResultMapper.insert(fdrnAlgorithmResult);
                // 提交成功
                return SysResult.success("脚本提交执行成功");
            }
        } catch (Exception e) {
            log.error("提交脚本失败", e);
            return SysResult.fail("提交脚本失败");
        }
    }

    /**
     * 写入结果
     */
    @Override
    public void writeResult(FdrnAlgorithmResult fdrnAlgorithmResult) {
        log.info("写入结果：{}", fdrnAlgorithmResult);
        fdrnAlgorithmResultMapper.updateByPrimaryKeySelective(fdrnAlgorithmResult);
    }

}
