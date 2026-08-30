package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.ToolExternalBindingDao;
import com.nxin.chatbot.digital.domain.ToolExternalBinding;
import com.nxin.chatbot.digital.service.ToolExternalBindingService;
import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ToolExternalBindingServiceImpl implements ToolExternalBindingService {
    private static final Logger log = LoggerFactory.getLogger(ToolExternalBindingServiceImpl.class);

    @Resource
    private ToolExternalBindingDao toolExternalBindingDao;

    @Override
    public void deleteById(Long id) {
        if (id == null) {
            return;
        }
        ToolExternalBinding existing = toolExternalBindingDao.selectByPrimaryKey(id);
        if (existing == null) {
            log.warn("ToolExternalBinding deleteById 记录不存在, id={}", id);
            return;
        }
        toolExternalBindingDao.deleteByPrimaryKey(id);
    }

    @Override
    public Map<String, Long> loadActiveToolIdByExternalIds(Collection<String> externalIds) {
        if (externalIds == null || externalIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ToolExternalBinding> rows = toolExternalBindingDao.selectActiveListByExternalIdsAndBindingType(
            externalIds, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Long> externalToToolId = new HashMap<>(rows.size());
        for (ToolExternalBinding row : rows) {
            if (row == null || row.getToolId() == null || StringUtils.isBlank(row.getExternalId())) {
                continue;
            }
            externalToToolId.putIfAbsent(row.getExternalId().trim(), row.getToolId());
        }
        return externalToToolId;
    }

    @Override
    public void evictActiveBindingCacheForExternalId(byte bindingType, String externalId) {
        // TODO 后续根据业务实现
    }
}
