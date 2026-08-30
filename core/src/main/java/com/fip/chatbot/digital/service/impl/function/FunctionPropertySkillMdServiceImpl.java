package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionPropertyDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import com.nxin.chatbot.digital.domain.param.SkillMdDescriptionBackfillParam;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.function.FunctionPropertySkillMdService;
import com.nxin.chatbot.digital.support.SkillMdDescriptionSupport;
import com.nxin.chatbot.digital.vo.SkillMdDescriptionBackfillCandidateVo;
import com.nxin.chatbot.digital.vo.SkillMdDescriptionBackfillResultVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Service
public class FunctionPropertySkillMdServiceImpl implements FunctionPropertySkillMdService {

    private static final Logger logger = LoggerFactory.getLogger(FunctionPropertySkillMdServiceImpl.class);

    @Resource
    private FunctionPropertyDao functionPropertyDao;

    @Resource
    private FunctionDetailDao functionDetailDao;

    @Resource
    private RedisCache redisCache;

    @Override
    public void syncFromProcessDescIfStandard(Long functionId, Integer versionType, String processDesc, String code) {
        if (functionId == null || !FunctionVersionTypeEnum.isStandard(versionType)) {
            return;
        }
        if (StringUtils.isBlank(processDesc)) {
            return;
        }
        try {
            Optional<String> skillMdDescription =
                SkillMdDescriptionSupport.extractDescription(processDesc, functionId, code);
            if (skillMdDescription.isEmpty()) {
                return;
            }
            FunctionProperty property = functionPropertyDao.selectByFunctionId(functionId);
            if (property == null) {
                logger.warn("[skill-md-desc] property row missing, functionId={}, code={}", functionId, code);
                return;
            }
            FunctionProperty update = new FunctionProperty();
            update.setId(property.getId());
            update.setSkillMdDescription(skillMdDescription.get());
            update.setUpdateTime(new Date());
            functionPropertyDao.updateByPrimaryKeySelective(update);
            logger.info("[skill-md-desc] synced functionId={}, code={}", functionId, code);
        } finally {
            evictStandardSkillDescCache(functionId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> backfillSkillMdDescription(SkillMdDescriptionBackfillParam param) {
        if (param == null) {
            param = new SkillMdDescriptionBackfillParam();
        }
        boolean force = Boolean.TRUE.equals(param.getForce());
        Long functionId = param.getFunctionId();
        String code = StringUtils.trimToNull(param.getCode());
        if (functionId == null && code != null) {
            FunctionDetail detail = functionDetailDao.selectByCode(code);
            if (detail == null) {
                return SysResult.fail("技能不存在");
            }
            functionId = detail.getId();
        }
        List<SkillMdDescriptionBackfillCandidateVo> candidates =
            functionPropertyDao.selectSkillMdDescriptionBackfillCandidates(functionId, code, force);
        SkillMdDescriptionBackfillResultVo result = new SkillMdDescriptionBackfillResultVo();
        result.setTotal(candidates.size());
        for (SkillMdDescriptionBackfillCandidateVo candidate : candidates) {
            try {
                Optional<String> parsed = SkillMdDescriptionSupport.extractDescription(
                    candidate.getProcessDesc(), candidate.getFunctionId(), candidate.getCode());
                if (parsed.isEmpty()) {
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }
                FunctionProperty update = new FunctionProperty();
                update.setId(candidate.getPropertyId());
                update.setSkillMdDescription(parsed.get());
                update.setUpdateTime(new Date());
                functionPropertyDao.updateByPrimaryKeySelective(update);
                evictStandardSkillDescCache(candidate.getFunctionId());
                result.setSuccess(result.getSuccess() + 1);
            } catch (RuntimeException ex) {
                result.setFailed(result.getFailed() + 1);
                logger.error("[skill-md-desc] backfill failed functionId={}, code={}",
                    candidate.getFunctionId(), candidate.getCode(), ex);
            }
        }
        logger.info("[skill-md-desc] backfill done total={}, success={}, skipped={}, failed={}, force={}",
            result.getTotal(), result.getSuccess(), result.getSkipped(), result.getFailed(), force);
        return SysResult.success(result);
    }

    private void evictStandardSkillDescCache(Long functionId) {
        if (functionId == null) {
            return;
        }
        redisCache.deleteObject(RedisConstants.getFunctionStandardSkillDescCacheKey(functionId));
    }
}
