package com.nxin.chatbot.dophin.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.dolphin.DolphinSchedulerClient;
import com.nxin.chatbot.digital.dao.ScriptInfoDao;
import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.nxin.chatbot.dophin.service.DolphinService;
import com.nxin.chatbot.dophin.domain.ProcessDefinition;
import com.nxin.chatbot.dophin.domain.ProcessSchedule;
import com.nxin.chatbot.dophin.domain.TaskDetail;
import com.nxin.common.utils.CommonUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * @Description: 定时任务相关
 * @Author: wenyongyuan
 * @Date: 2025/7/23
 **/
@Slf4j
@Service
public class DolphinServiceImpl implements DolphinService {

    @Value("${local.domain:http://127.0.0.1:8080}")
    private String localDomain;

    @Resource
    private DolphinSchedulerClient dolphinSchedulerClient;
    @Resource
    private ScriptInfoDao scriptInfoDao;


    @Override
   public ProcessDefinition reqCreateSchedule(ScriptInfo param, Long userId, Long scriptRecordId){
        log.error("创建定时任务 param:{}, userId:【{}】, scriptRecordId:{}", param, userId,scriptRecordId);
        String name = param.getName();
        String description = param.getDescription();
        Long taskCode = getTaskCode(userId);
        // 创建工作流
        String taskUrl = localDomain + "/api/dolphin/v1/script/execute";
        return dolphinSchedulerClient.createProcessDefinition(name, description, taskCode.toString(), Math.toIntExact(scriptRecordId), taskUrl);
    }

    @Override
    public TaskDetail create(ScriptInfo param, Long userId, Long id, String crontab) {
        TaskDetail taskDetail = new TaskDetail();
        taskDetail.setScheduleExecuteType(2);
        // 创建流程定时
        ProcessDefinition definitionResult = reqCreateSchedule(param, userId, id);
        log.info("创建流程定时成功，param:[{}],userId:[{}],id:[{}],result:[{}]", param, userId, id, definitionResult);
        BeanUtils.copyProperties(definitionResult, taskDetail);
        // 更新数据库
        ScriptInfo updateScriptInfo = new ScriptInfo();
        updateScriptInfo.setId(id);
        updateScriptInfo.setTaskId(definitionResult.getCode().toString());
        updateScriptInfo.setTaskType(1);
        updateScriptInfo.setExecutionType(2);
        String releaseState = "ONLINE";
        // 更新流程定义为上线中的状态
        boolean b = dolphinSchedulerClient.updateProcessDefinitionReleaseState(definitionResult.getCode().toString(), definitionResult.getName(), releaseState);
        log.info("更改流程定义为上线状态,code:[{}],name:[{}],result:[{}]", definitionResult.getCode(), definitionResult.getName(), b);
        if (!b){
            throw new RuntimeException("更改流程定义为上线状态失败");
        }
        taskDetail.setReleaseState(releaseState);
        // 创建定时任务
        // 今日凌晨
        String startTime = DateTimeUtils.dateFormat(DateTimeUtils.getMinusDaysZero(0), DateTimeUtils.DEFAULT_DATE_TIME_FORMAT);
        // 100年后的日期
        String endTime = DateTimeUtils.dateFormat(DateTimeUtils.addYears(100), DateTimeUtils.DEFAULT_DATE_TIME_FORMAT);
        ProcessSchedule processSchedule = dolphinSchedulerClient.reqCreateSchedule(definitionResult.getCode().toString(), startTime, endTime, crontab);
        taskDetail.setScheduleReleaseState(processSchedule.getReleaseState());
        taskDetail.setScheduleId(processSchedule.getId());
        taskDetail.setScheduleCreateTime(processSchedule.getCreateTime());
        taskDetail.setScheduleUpdateTime(processSchedule.getUpdateTime());
        taskDetail.setScheduleStartTime(processSchedule.getStartTime());
        taskDetail.setScheduleEndTime(processSchedule.getEndTime());
        taskDetail.setScheduleCrontab(crontab);
        // 更新任务为上线状态
        boolean scheduleReleaseState = dolphinSchedulerClient.updateScheduleReleaseState(processSchedule.getId(), "online");
        log.info("更改定时任务为上线状态,id:[{}],result:[{}]", processSchedule.getId(), scheduleReleaseState);
        if (!scheduleReleaseState){
            throw new RuntimeException("更改定时任务为上线状态失败");
        }
        taskDetail.setScheduleReleaseState("ONLINE");
        updateScriptInfo.setTaskDetail(JSONObject.toJSONString(taskDetail));
        scriptInfoDao.updateByPrimaryKeySelective(updateScriptInfo);
        return taskDetail;
    }

    @Override
    public TaskDetail update(TaskDetail param, Long scriptRecordId, String crontab) {
        // 先校验表达式合理性
        boolean validCronExpression = CommonUtils.isValidCronExpression(crontab);
        if (!validCronExpression){
            throw new RuntimeException("定时任务表达式格式错误");
        }
        Integer scheduleId = param.getScheduleId();
        // 先将定时任务更新为下线状态
        boolean offLineResult = dolphinSchedulerClient.updateScheduleReleaseState(scheduleId, "offline");
        log.info("更改定时任务为下线状态,id:[{}],result:[{}]", param.getScheduleId(), offLineResult);
        if (!offLineResult){
            log.error("更改定时任务为下线状态失败，scheduleId:{}", scheduleId);
            throw new RuntimeException("更改定时任务为下线状态失败");
        }
        Long code = param.getCode();
        // 更新定时任务周期函数
        String startTime = DateTimeUtils.dateFormat(param.getScheduleStartTime(), DateTimeUtils.DEFAULT_DATE_TIME_FORMAT);
        String endTime = DateTimeUtils.dateFormat(param.getScheduleEndTime(), DateTimeUtils.DEFAULT_DATE_TIME_FORMAT);
        Boolean updateScheduleResult = dolphinSchedulerClient.updateSchedule(String.valueOf(code), startTime, endTime, crontab, scheduleId);
        if (!updateScheduleResult){
            log.error("更新定时任务失败，scheduleId:{}", scheduleId);
            throw new RuntimeException("更新定时任务失败");
        }
        // 再将定时任务更新为上线状态
        boolean onLineResult = dolphinSchedulerClient.updateScheduleReleaseState(scheduleId, "online");
        log.info("更改定时任务为上线状态,id:[{}],result:[{}]", scheduleId, onLineResult);
        if (!onLineResult){
            log.error("更改定时任务为上线状态失败，scheduleId:{}", scheduleId);
            throw new RuntimeException("更改定时任务为上线状态失败");
        }
        // 更新数据库
        ScriptInfo updateScriptInfo = new ScriptInfo();
        updateScriptInfo.setId(scriptRecordId);
        param.setScheduleCrontab(crontab);
        updateScriptInfo.setTaskDetail(JSONObject.toJSONString(param));
        scriptInfoDao.updateByPrimaryKeySelective(updateScriptInfo);
        return param;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String definitionCode, Long scriptRecordId, String definitionName) {
        ScriptInfo selectByPrimaryKey = scriptInfoDao.selectByPrimaryKey(scriptRecordId);
        if (null == selectByPrimaryKey) {
            log.error("删除失败，该脚本不存在，scriptRecordId:{}", scriptRecordId);
            throw new RuntimeException("删除失败，该脚本不存在");
        }
        // 先将定时任务更新为下线状态
        boolean offLineResult = dolphinSchedulerClient.updateProcessDefinitionReleaseState(definitionCode, definitionName, "OFFLINE");
        log.info("更改工作流定义为下线状态,definitionCode:[{}],result:[{}]", definitionCode, offLineResult);
        if (!offLineResult) {
            log.error("更改工作流定义为下线状态失败，definitionCode:{}", definitionCode);
            throw new RuntimeException("更改工作流定义为下线状态失败");
        }
        // 删除工作流定义
        boolean deleteScheduleResult = dolphinSchedulerClient.deleteProcessDefinition(definitionCode);
        log.info("删除工作流定义,definitionCode:[{}],result:[{}]", definitionCode, deleteScheduleResult);
        if (!deleteScheduleResult) {
            log.error("删除工作流定义失败，definitionCode:{}", definitionCode);
            throw new RuntimeException("删除工作流定义失败");
        }
        // 更新数据库
        ScriptInfo updateScriptInfo = new ScriptInfo();
        updateScriptInfo.setId(scriptRecordId);
        TaskDetail parse = JSONObject.parseObject(selectByPrimaryKey.getTaskDetail(), TaskDetail.class);
        parse.setScheduleReleaseState("OFFLINE");
        parse.setReleaseState("OFFLINE");
        updateScriptInfo.setTaskId("");
        updateScriptInfo.setTaskType(0);
        updateScriptInfo.setTaskDetail(JSONObject.toJSONString(parse));
        scriptInfoDao.updateByPrimaryKeySelective(updateScriptInfo);
    }


    private Long getTaskCode(Long userId){
        return System.currentTimeMillis() + userId;
    }
}
