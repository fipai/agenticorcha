package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.ActivationRecordDao;
import com.nxin.chatbot.digital.domain.function.ActivationRecord;
import com.nxin.chatbot.digital.domain.param.ActivationRecordParam;
import com.nxin.chatbot.digital.service.ActivationRecordService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * @Description: 开通记录
 * @Author: wenyongyuan
 * @Date: 2025/11/8
 **/
@Slf4j
@Service
public class ActivationRecordServiceImpl implements ActivationRecordService {
    @Resource
    private ActivationRecordDao activationRecordDao;

    @Override
    public SysResult addActivationRecord(ActivationRecordParam activationRecordParam) {
        Long enterpriseId = activationRecordParam.getEnterpriseId();
        if (null == enterpriseId) {
            log.warn("enterpriseId is null!");
            return SysResult.fail("企业ID不能为空");
        }
        Long functionId = activationRecordParam.getFunctionId();
        // 查询企业已经开通的数字人列表
        List<ActivationRecord> activationRecords = activationRecordDao.selectByEnterpriseIdAndFunctionId(enterpriseId, functionId);
        List<Long> activatedHumanIdList = activationRecords.stream().map(ActivationRecord::getHumanId).toList();
        List<Long> humanIdList = activationRecordParam.getHumanIdList();
        // 需要开通的数字人列表
        List<Long> notActivatedHumanIdList = humanIdList.stream().filter(item -> !activatedHumanIdList.contains(item)).toList();
        if (CollectionUtils.isEmpty(notActivatedHumanIdList)) {
            log.warn("notActivatedHumanIdList is empty!, param: [{}]", activationRecordParam);
            return SysResult.fail("没有需要开通的数字人");
        }
        Long boId = activationRecordParam.getBoId();
        String userName = activationRecordParam.getUserName();
        List<ActivationRecord> activationRecordList = new ArrayList<>();
        // 生成订单id
        String orderId = generateOrderNumber();
        for (Long l : notActivatedHumanIdList) {
            ActivationRecord activationRecord = new ActivationRecord();
            activationRecord.setEnterpriseId(enterpriseId);
            activationRecord.setFunctionId(functionId);
            activationRecord.setHumanId(l);
            activationRecord.setActivationUserId(boId);
            activationRecord.setActivationUserName(userName);
            activationRecord.setCreateBy(boId);
            activationRecord.setUpdateBy(boId);
            activationRecord.setOrderId(orderId);
            activationRecordList.add(activationRecord);
        }
        activationRecordDao.batchInsert(activationRecordList);
        return SysResult.success("开通成功");
    }

        /**
         * 生成订单号
         * 1. 格式化当前时间（包含毫秒）：年月日时分秒毫秒（共17位）
         * 2. 生成4位随机数（确保整体长度与示例接近，可按需调整位数）
         * 3. 拼接结果
         */
    public static String generateOrderNumber() {
        // 1. 格式化当前时间（包含毫秒）：年月日时分秒毫秒（共17位）
        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
        String dateTimeWithMs = now.format(formatter);
        // 2. 生成4位随机数（确保整体长度与示例接近，可按需调整位数）
        // 示例订单号202511081626560009087共21位：17位（含毫秒）+4位随机数=21位
        int randomNum = ThreadLocalRandom.current().nextInt(10000); // 0-9999的随机数
        String randomPart = String.format("%04d", randomNum); // 补前导0确保4位
        // 3. 拼接结果
        return dateTimeWithMs + randomPart;
    }
}
