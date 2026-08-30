package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.ScriptInfoDao;
import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.nxin.chatbot.digital.service.ScriptInfoService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static com.nxin.chatbot.common.constants.ConstantConfig.EXEC_SCRIPT_URL;

/**
 * @author jinxl
 */
@Service
@Slf4j
public class ScriptInfoServiceImpl implements ScriptInfoService {
    @Value("${local.domain:http://127.0.0.1:8080}")
    private String localDomain;

    @Resource
    private ScriptInfoDao scriptInfoDao;

    /**
     * 增加查询执行结果接口
     */
    @Override
    public SysResult<?> queryExecuteResult(Long scriptPrimaryKeyId) {
        try {
            ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(scriptPrimaryKeyId);
            if (null == selectByPrimaryKey) {
                log.warn("脚本：【{}】不存在", scriptPrimaryKeyId);
                throw new RuntimeException("脚本不存在");
            }
            String resultStr = reqQueryExecuteResult(selectByPrimaryKey.getScriptId());
            return SysResult.success(0, "", resultStr);
        } catch (Exception e) {
            log.error("查询脚本执行结果失败", e);
            return SysResult.fail("查询脚本执行结果失败，" + e.getMessage());
        }
    }

    @NotNull
    private static String reqQueryExecuteResult(String scriptId) throws Exception {
        if (StringUtils.isBlank(scriptId)) {
            throw new RuntimeException("脚本id不能为空");
        }
        String resultStr = OkHttpClientManager.getRequest(EXEC_SCRIPT_URL + "/result/" + scriptId,
                null, 6000);
        log.info("查询脚本执行结果：{}", resultStr);
        JSONObject jsonObject = JSONObject.parseObject(resultStr);
        Integer code = jsonObject.getInteger("code");
        if (code != 0) {
            throw new RuntimeException(jsonObject.getString("error"));
        }
        return jsonObject.getString("data");
    }


    /**
     * 更新脚本
     *
     * @param param
     * @return
     */
    @Override
    public SysResult<?> updateScript(ScriptInfo param, Long id) {
        log.info("更新脚本：{}, id:【{}】", param, id);
        param.setId(id);
        ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(id);
        if (null == selectByPrimaryKey) {
            log.warn("脚本：【{}】不存在", param.getId());
            throw new RuntimeException("脚本不存在");
        }
        Integer type = selectByPrimaryKey.getType();
        if (null == type) {
            throw new RuntimeException("脚本类型不能为空");
        }
        try {
            if (type == 3) {
                // 分两步：提交脚本
                Map<String, String> params = new HashMap<>();
                params.put("id", selectByPrimaryKey.getScriptId());
                params.put("name", selectByPrimaryKey.getName());
                String dependency = param.getDependency();
                if (null == dependency) {
                    dependency = "";
                }
                params.put("dependency", dependency);
                params.put("script", param.getContent());

                log.info("更新脚本：{}", params);
                String resultStr = OkHttpClientManager.putRequest(EXEC_SCRIPT_URL + "/script", JSONObject.toJSONString(params),
                        null, 6000);
                log.info("更新脚本结果：{}", resultStr);
                JSONObject jsonObject = JSONObject.parseObject(resultStr);
                if (jsonObject.getInteger("code") != 0) {
                    return SysResult.fail(jsonObject.getString("error"));
                } else {
                    String taskDetail = selectByPrimaryKey.getTaskDetail();
                    if (StringUtils.isBlank(taskDetail)) {
                        taskDetail = "{}";
                    }
                    JSONObject jsonObject1 = JSONObject.parseObject(taskDetail);
                    jsonObject1.put("updateTime", new Date());
                    ScriptInfo updateInfo = new ScriptInfo();
                    updateInfo.setId(id);
                    updateInfo.setDependency(dependency);
                    updateInfo.setTaskDetail(jsonObject1.toJSONString());
                    updateInfo.setContent(param.getContent());
                    scriptInfoDao.updateByPrimaryKeySelective(updateInfo);
                    // 提交成功
                    return SysResult.success("更新脚本执行成功", param);
                }
            } else if (type == 4) {
                // 提交SQL
                // 分两步：提交脚本
                Map<String, String> params = new HashMap<>();
                params.put("id", selectByPrimaryKey.getScriptId());
                params.put("description", param.getDescription());
                params.put("script", param.getContent());
                log.info("更新脚本：{}", params);
                String resultStr = OkHttpClientManager.putRequest(EXEC_SCRIPT_URL + "/sql", JSONObject.toJSONString(params),
                        null, 6000);
                log.info("更新脚本结果：{}", resultStr);
                JSONObject jsonObject = JSONObject.parseObject(resultStr);
                if (jsonObject.getInteger("code") != 0) {
                    return SysResult.fail(jsonObject.getString("error"));
                } else {
                    String taskDetail = selectByPrimaryKey.getTaskDetail();
                    if (StringUtils.isBlank(taskDetail)) {
                        taskDetail = "{}";
                    }
                    JSONObject jsonObject1 = JSONObject.parseObject(taskDetail);
                    jsonObject1.put("updateTime", new Date());
                    ScriptInfo updateInfo = new ScriptInfo();
                    updateInfo.setId(id);
                    updateInfo.setDescription(param.getDescription());
                    updateInfo.setContent(param.getContent());
                    updateInfo.setTaskDetail(jsonObject1.toJSONString());
                    scriptInfoDao.updateByPrimaryKeySelective(updateInfo);
                    // 提交成功
                    return SysResult.success("更新脚本执行成功", param);
                }
            } else {
                log.warn("脚本类型错误：{}", type);
                throw new RuntimeException("脚本类型错误");
            }
        } catch (Exception e) {
            log.error("更新脚本失败", e);
            return SysResult.fail("更新脚本失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> insertScript(ScriptInfo param) {
        Integer type = param.getType();
        if (null == type) {
            throw new RuntimeException("脚本类型不能为空");
        }
        try {
            if (type == 3) {
                Map<String, String> params = new HashMap<>();
                params.put("name", param.getName());
                String dependency = param.getDependency();
                if (null == dependency) {
                    dependency = "";
                }
                params.put("dependency", dependency);
                params.put("script", param.getContent());
                log.info("提交脚本：{}", params);
                String resultStr = OkHttpClientManager.postRequest(EXEC_SCRIPT_URL + "/script", JSONObject.toJSONString(params),
                        null, 6000);
                log.info("提交脚本结果：{}", resultStr);
                JSONObject jsonObject = JSONObject.parseObject(resultStr);
                if (jsonObject.getInteger("code") != 0) {
                    return SysResult.fail(jsonObject.getString("error"));
                } else {
                    param.setScriptId(jsonObject.getString("data"));
                    JSONObject executionResultObj = new JSONObject();
                    executionResultObj.put("addTime", new Date());
                    executionResultObj.put("executeState", "init");
                    param.setExecutionResult(executionResultObj.toString());
                    scriptInfoDao.insertSelective(param);
                    // 提交成功
                    return SysResult.success("脚本提交成功", param);
                }
            } else if (type == 4) {
                Map<String, String> params = new HashMap<>();
                params.put("description", param.getDescription());
                params.put("data_source", param.getDependency());
                params.put("script", param.getContent());
                log.info("提交SQL：{}", params);
                String resultStr = OkHttpClientManager.postRequest(EXEC_SCRIPT_URL + "/sql", JSONObject.toJSONString(params),
                        null, 6000);
                log.info("提交SQL结果：{}", resultStr);
                JSONObject jsonObject = JSONObject.parseObject(resultStr);
                if (jsonObject.getInteger("code") != 0) {
                    return SysResult.fail(jsonObject.getString("error"));
                } else {
                    param.setScriptId(jsonObject.getString("data"));
                    JSONObject executionResultObj = new JSONObject();
                    executionResultObj.put("addTime", new Date());
                    executionResultObj.put("executeState", "init");
                    param.setExecutionResult(executionResultObj.toString());
                    scriptInfoDao.insertSelective(param);
                    // 提交成功
                    return SysResult.success("脚本提交成功", param);
                }
            } else {
                log.warn("不支持的脚本类型，type:【{}】", type);
                throw new RuntimeException("不支持的脚本类型");
            }
        } catch (Exception e) {
            log.error("提交脚本失败", e);
            return SysResult.fail("提交脚本失败");
        }
    }


    @Override
    public SysResult<?> executeScript(Long scriptPrimaryKeyId) {
        log.info("执行脚本：【{}】", scriptPrimaryKeyId);
        ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(scriptPrimaryKeyId);
        if (null == selectByPrimaryKey) {
            log.warn("脚本：【{}】不存在", scriptPrimaryKeyId);
            throw new RuntimeException("脚本不存在");
        }
        String scriptId = selectByPrimaryKey.getScriptId();
        Map<String, String> params = new HashMap<>();
        params.put("id", scriptId);
        params.put("body", String.format("id=%s", selectByPrimaryKey.getId()));
        String callbackUrl = localDomain + "/api/portal/v1/script/execute/callback";
        params.put("url", callbackUrl);
        try {
            log.info("执行脚本：{}", params);
            String resultStr = HttpClientService.doPostForm(EXEC_SCRIPT_URL + "/exec", new HashMap<>(),
                    params, StandardCharsets.UTF_8);
            log.info("执行脚本结果：{}", resultStr);
            JSONObject jsonObject = JSONObject.parseObject(resultStr);
            if (jsonObject.getInteger("code") != 0) {
                return SysResult.fail(jsonObject.getString("error"));
            } else {
                Boolean aBoolean = jsonObject.getBoolean("data");
                ScriptInfo updateEntity = new ScriptInfo();
                updateEntity.setId(scriptPrimaryKeyId);
                JSONObject executeResultObj;
                String executionResult = selectByPrimaryKey.getExecutionResult();
                if (StringUtils.isBlank(executionResult)) {
                    executeResultObj = new JSONObject();
                } else {
                    executeResultObj = JSONObject.parseObject(executionResult);
                }
                executeResultObj.put("executeState", "running");
                executeResultObj.put("executeTime", new Date());
                updateEntity.setExecutionResult(executeResultObj.toString());
                scriptInfoDao.updateByPrimaryKeySelective(updateEntity);
                return SysResult.success("脚本执行成功", aBoolean);
            }
        } catch (Exception e) {
            log.error("执行脚本失败", e);
            return SysResult.fail("执行脚本失败");
        }
    }

    @Override
    public SysResult<?> deleteScript(Long scriptPrimaryKeyId) {
        log.info("删除脚本：【{}】", scriptPrimaryKeyId);
        ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(scriptPrimaryKeyId);
        if (null == selectByPrimaryKey) {
            log.warn("脚本：【{}】不存在", scriptPrimaryKeyId);
            throw new RuntimeException("脚本不存在");
        }
        try {
            Integer type = selectByPrimaryKey.getType();
            String scriptId = selectByPrimaryKey.getScriptId();
            String reqUrl;
            if (type == 3) {
                reqUrl = EXEC_SCRIPT_URL + "/script/" + scriptId;
            } else if (type == 4) {
                reqUrl = EXEC_SCRIPT_URL + "/sql/" + scriptId;
            } else {
                log.warn("不支持的脚本类型，type:【{}】", type);
                throw new RuntimeException("不支持的脚本类型");
            }
            log.info("删除脚本, reqUrl:【{}】", reqUrl);
            String resultStr = HttpClientService.doDelete(reqUrl, new HashMap<>(), null);
            log.info("删除脚本结果：{}", resultStr);
            JSONObject jsonObject = JSONObject.parseObject(resultStr);
            if (jsonObject.getInteger("code") != 0) {
                return SysResult.fail(jsonObject.getString("error"));
            } else {
                scriptInfoDao.deleteByPrimaryKey(scriptPrimaryKeyId);
                return SysResult.success("删除脚本成功");
            }
        } catch (Exception e) {
            log.error("删除脚本失败", e);
            return SysResult.fail("删除脚本失败");
        }
    }

    @Override
    public void executeScriptCallback(ScriptInfo scriptInfo) {
        log.info("脚本执行回调：{}", scriptInfo);
        Long id = scriptInfo.getId();
        if (null == id) {
            log.warn("执行脚本回调,脚本id为空");
            return;
        }
        ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(id);
        if (null == selectByPrimaryKey) {
            log.error("执行脚本回调,脚本不存在");
            return;
        }
        ScriptInfo updateScript = new ScriptInfo();
        updateScript.setId(id);
        JSONObject executeResult;
        String executionResult = selectByPrimaryKey.getExecutionResult();
        if (StringUtils.isBlank(executionResult)) {
            executeResult = new JSONObject();
        } else {
            executeResult = JSONObject.parseObject(executionResult);
        }
        executeResult.put("executeState", "finished");
        executeResult.put("finishedTime", new Date());
        // 查询脚本执行结果
        String s = "";
        try {
            s = reqQueryExecuteResult(selectByPrimaryKey.getScriptId());
        } catch (Exception e) {
            log.error("执行脚本回调,查询脚本执行结果失败", e);
        }
        executeResult.put("executeResult", s);
        updateScript.setExecutionResult(executeResult.toString());
        scriptInfoDao.updateByPrimaryKeySelective(updateScript);
    }
}
