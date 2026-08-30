package com.nxin.chatbot.digital.service.impl;


import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.HumanExternalBindingDao;
import com.nxin.chatbot.digital.domain.HumanExternalBinding;
import com.nxin.chatbot.digital.service.HumanExternalBindingService;

import jakarta.annotation.Resource;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import org.springframework.util.CollectionUtils;


@Service

public class HumanExternalBindingServiceImpl implements HumanExternalBindingService {


    @Resource

    private HumanExternalBindingDao humanExternalBindingDao;


    @Override

    public List<HumanExternalBinding> listActiveByHumanIdsAndBindingType(List<Long> humanIds, Byte bindingType) {

        if (CollectionUtils.isEmpty(humanIds) || bindingType == null) {

            return Collections.emptyList();

        }

        return humanExternalBindingDao.selectActiveListByHumanIdsAndBindingType(humanIds, bindingType);
    }

    @Override
    public Map<Long, HumanExternalBinding> mapActiveUniSphereBindingByHumanIds(List<Long> humanIds) {
        List<HumanExternalBinding> rows =
            listActiveByHumanIdsAndBindingType(humanIds, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, HumanExternalBinding> out = new LinkedHashMap<>(rows.size());
        for (HumanExternalBinding b : rows) {
            Long hid = b.getHumanId();
            if (hid == null) {
                continue;
            }
            out.putIfAbsent(hid, b);
        }
        return out;
    }
}

