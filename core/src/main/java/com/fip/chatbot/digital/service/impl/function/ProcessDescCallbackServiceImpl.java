package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionPropertyDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import com.nxin.chatbot.digital.enums.FunctionDetailCreateStateEnum;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.ProcessDescCallbackService;
import com.nxin.chatbot.digital.service.function.FunctionPropertySkillMdService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;

@Service
public class ProcessDescCallbackServiceImpl implements ProcessDescCallbackService {

    private static final Logger logger = LoggerFactory.getLogger(ProcessDescCallbackServiceImpl.class);

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private FunctionPropertyDao functionPropertyDao;

    @Resource
    private CacheManageService cacheManageService;

    @Resource
    private FunctionChangedEventPublisher functionChangedEventPublisher;

    @Resource
    private FunctionPropertySkillMdService functionPropertySkillMdService;

    @Override
    public Optional<String> handleThirdPartyCallback(String code, String status,
                                                     String processDesc) {
        if (StringUtils.isBlank(status)) {
            logger.warn("[process-desc-callback] status is empty");
            return Optional.of("status不能为空");
        }
        FunctionDetail detail = functionDetailDao.selectByCode(StringUtils.trim(code));
        if (detail == null) {
            logger.warn("[process-desc-callback] code={} not found", code);
            return Optional.of("技能不存在");
        }
        Long resolvedFunctionId = detail.getId();
        String resolvedCode = detail.getCode();
        Integer state = detail.getState();
        if (state == null || FunctionDetailStateEnum.DELETED.matches(state)) {
            logger.warn("[process-desc-callback] state is deleted, code={}", code);
            return Optional.of("技能已删除，无法回调");
        }
        Optional<FunctionDetailCreateStateEnum> callbackCreateState =
            FunctionDetailCreateStateEnum.resolveProcessDescCallbackStatus(status);
        if (callbackCreateState.isEmpty()) {
            return Optional.of("status无效");
        }
        FunctionDetailCreateStateEnum createStateEnum = callbackCreateState.get();
        return switch (createStateEnum) {
            case PRELIMINARY_CREATED -> {
                finishPreliminaryCreated(resolvedFunctionId, resolvedCode);
                yield Optional.empty();
            }
            case CREATION_COMPLETE -> {
                finishCreationComplete(detail, resolvedCode, processDesc);
                yield Optional.empty();
            }
            case CREATION_FAILED, BASIC_DATA_ONLY -> {
                finishCreationNotSucceeded(resolvedFunctionId, resolvedCode, processDesc, createStateEnum);
                yield Optional.empty();
            }
            default -> Optional.of("status无效");
        };
    }

    /** 回调 status=1：初步创建完成（createState→1） */
    private void finishPreliminaryCreated(Long functionId, String code) {
        updateCreateStateOnly(functionId, FunctionDetailCreateStateEnum.PRELIMINARY_CREATED.getCode());
        clearCaches(code, functionId);
        logger.info("[process-desc-callback] preliminary created functionId={}, createState→1", functionId);
    }

    /** 回调 status=2：创建流程完成，落库 process_desc 并更新 createState→2（沙箱写入在 publish 时执行）。 */
    private void finishCreationComplete(FunctionDetail detail, String code, String processDesc) {
        Long functionId = detail.getId();
        if (StringUtils.isBlank(processDesc)) {
            logger.warn("[process-desc-callback] processDesc is empty, functionId={}", functionId);
            throw new RuntimeException("processDesc不能为空");
        }
        saveProcessDesc(detail, processDesc);
        updateCreateStateOnly(functionId, FunctionDetailCreateStateEnum.CREATION_COMPLETE.getCode());
        clearCaches(code, functionId);
        functionChangedEventPublisher.publishChanged(functionId);
        logger.info("[process-desc-callback] creation complete functionId={}, createState→2", functionId);
    }

    /** 回调 status=3/4：创建未成功（仅 createState 码值不同，处理逻辑一致）。 */
    private void finishCreationNotSucceeded(Long functionId, String code, String reason,
                                            FunctionDetailCreateStateEnum createState) {
        updateCreateStateOnly(functionId, createState.getCode());
        clearCaches(code, functionId);
        logger.warn("[process-desc-callback] creation not succeeded functionId={}, createState={}, reason={}",
            functionId, createState.getCode(), reason);
    }

    /** 回调仅更新 create_state，不修改 lifecycle state。 */
    private void updateCreateStateOnly(Long functionId, int createState) {
        functionDetailDao.updateCreateStateById(functionId, createState);
    }

    private void saveProcessDesc(FunctionDetail detail, String processDesc) {
        Long functionId = detail.getId();
        FunctionProperty property = functionPropertyDao.selectByFunctionId(functionId);
        if (property == null) {
            property = new FunctionProperty();
            property.setFunctionId(functionId);
            property.setProcessDesc(processDesc);
            property.setUpdateBy(0L);
            property.setUpdateTime(new Date());
            functionPropertyDao.insertSelective(property);
        } else {
            FunctionProperty update = new FunctionProperty();
            update.setId(property.getId());
            update.setProcessDesc(processDesc);
            update.setUpdateTime(new Date());
            functionPropertyDao.updateByPrimaryKeySelective(update);
        }
        functionPropertySkillMdService.syncFromProcessDescIfStandard(
            functionId, detail.getVersionType(), processDesc, detail.getCode());
    }

    private void clearCaches(String code, Long functionId) {
        cacheManageService.evictFunctionDetailWriteCaches(code, functionId);
    }
}
