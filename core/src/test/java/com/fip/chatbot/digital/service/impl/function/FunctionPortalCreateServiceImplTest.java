package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.DigitalFunctionDao;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.event.FunctionChangedEventPublisher;
import com.nxin.chatbot.digital.service.AssociateHumanService;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.service.function.FunctionPropertyService;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FunctionPortalCreateServiceImplTest {

    private static final Long BO_ID = 10001L;
    private static final String CODE = "abc123";

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private DigitalFunctionDao digitalFunctionDao;
    @Mock
    private FunctionExternalBindingService functionExternalBindingService;
    @Mock
    private FunctionChangedEventPublisher functionChangedEventPublisher;
    @Mock
    private CacheManageService cacheManageService;
    @Mock
    private FunctionPropertyService functionPropertyService;
    @Mock
    private AssociateHumanService associateHumanService;

    @InjectMocks
    private FunctionPortalCreateServiceImpl functionPortalCreateService;

    @Test
    void deleteSkill_shouldFailWhenVersionTypeNotStandard() {
        FunctionDetail detail = baseDetail();
        detail.setVersionType(FunctionVersionTypeEnum.LEGACY.getCode());
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertNotEquals(0, result.getCode());
        Assertions.assertEquals("暂不支持删除该版本技能", result.getMsg());
        verify(functionChangedEventPublisher, never()).publishDeleted(any());
    }

    @Test
    void deleteSkill_shouldFailWhenPersonalOwnerMismatch() {
        FunctionDetail detail = baseDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId("99999");
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals("您没有权限删除该技能", result.getMsg());
    }

    @Test
    void deleteSkill_shouldFailWhenBoundToDigitalHuman() {
        FunctionDetail detail = baseDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId(String.valueOf(BO_ID));
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);
        DigitalFunction df = new DigitalFunction();
        df.setHumanId(88L);
        when(digitalFunctionDao.selectByFunctionCode(CODE)).thenReturn(List.of(df));

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertTrue(result.getMsg().contains("绑定了数字人"));
    }

    @Test
    void deleteSkill_shouldIdempotentWhenAlreadyDeleted() {
        FunctionDetail detail = baseDetail();
        detail.setState(FunctionDetailStateEnum.DELETED.getCode());
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals(0, result.getCode());
        verify(functionChangedEventPublisher, never()).publishDeleted(any());
        verify(functionDetailDao, never()).updateByPrimaryKeySelective(any());
    }

    @Test
    void deleteSkill_shouldLogicalDeletePersonalSkill() {
        FunctionDetail detail = baseDetail();
        detail.setId(1L);
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId(String.valueOf(BO_ID));
        when(functionDetailDao.selectByCode(CODE)).thenReturn(detail);
        when(digitalFunctionDao.selectByFunctionCode(CODE)).thenReturn(Collections.emptyList());

        SysResult<?> result = functionPortalCreateService.deleteSkill(CODE, BO_ID);

        Assertions.assertEquals(0, result.getCode());
        verify(functionChangedEventPublisher).publishDeleted(detail);
        verify(functionDetailDao).updateByPrimaryKeySelective(any(FunctionDetail.class));
        verify(cacheManageService).evictFunctionDetailWriteCaches(eq(CODE), eq(1L));
        verify(functionDetailDao, never()).deleteByCode(any());
    }

    @Test
    void isPortalDeleteAllowed_shouldMatchDeleteSkillValidation() {
        FunctionDetail detail = baseDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_USER);
        detail.setOwnerId(String.valueOf(BO_ID));
        when(digitalFunctionDao.selectByFunctionCode(CODE)).thenReturn(Collections.emptyList());

        Assertions.assertTrue(functionPortalCreateService.isPortalDeleteAllowed(detail, BO_ID));

        detail.setVersionType(FunctionVersionTypeEnum.LEGACY.getCode());
        Assertions.assertFalse(functionPortalCreateService.isPortalDeleteAllowed(detail, BO_ID));

        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        detail.setOwnerId("99999");
        Assertions.assertFalse(functionPortalCreateService.isPortalDeleteAllowed(detail, BO_ID));

        detail.setOwnerId(String.valueOf(BO_ID));
        detail.setState(FunctionDetailStateEnum.DELETED.getCode());
        Assertions.assertFalse(functionPortalCreateService.isPortalDeleteAllowed(detail, BO_ID));
    }

    @Test
    void enrichPortalDeleteAllowed_shouldBatchQueryAndMatchSingleCheck() {
        FunctionSimpleDetailVo personal = simpleVo(1L, CODE, ConstantsSystem.FUNCTION_OWNER_TYPE_USER, String.valueOf(BO_ID),
            BO_ID, FunctionVersionTypeEnum.STANDARD.getCode(), FunctionDetailStateEnum.PUBLISHED.getCode());
        FunctionSimpleDetailVo storeSkill = simpleVo(2L, "store1", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM, null,
            99999L, FunctionVersionTypeEnum.STANDARD.getCode(), FunctionDetailStateEnum.PUBLISHED.getCode());
        FunctionSimpleDetailVo legacy = simpleVo(3L, "legacy1", ConstantsSystem.FUNCTION_OWNER_TYPE_USER, String.valueOf(BO_ID),
            BO_ID, FunctionVersionTypeEnum.LEGACY.getCode(), FunctionDetailStateEnum.PUBLISHED.getCode());

        when(digitalFunctionDao.selectByFunctionCodeList(List.of(CODE))).thenReturn(Collections.emptyList());

        functionPortalCreateService.enrichPortalDeleteAllowed(List.of(personal, storeSkill, legacy), BO_ID);

        Assertions.assertTrue(personal.getAllowDelete());
        Assertions.assertFalse(storeSkill.getAllowDelete());
        Assertions.assertFalse(legacy.getAllowDelete());
        verify(digitalFunctionDao).selectByFunctionCodeList(List.of(CODE));
        verify(functionExternalBindingService, never()).findFunctionIdsWithActiveBinding(anyCollection(), any(byte.class));
    }

    @Test
    void enrichPortalDeleteAllowed_shouldRejectSystemSkillWithUniSphereBinding() {
        FunctionSimpleDetailVo system = simpleVo(10L, "sys1", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM, null,
            BO_ID, FunctionVersionTypeEnum.STANDARD.getCode(), FunctionDetailStateEnum.PUBLISHED.getCode());
        when(functionExternalBindingService.findFunctionIdsWithActiveBinding(
            List.of(10L), ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)).thenReturn(Set.of(10L));
        when(digitalFunctionDao.selectByFunctionCodeList(List.of("sys1"))).thenReturn(Collections.emptyList());

        functionPortalCreateService.enrichPortalDeleteAllowed(List.of(system), BO_ID);

        Assertions.assertFalse(system.getAllowDelete());
    }

    private static FunctionSimpleDetailVo simpleVo(Long id, String code, int ownerType, String ownerId,
        Long createBoId, int versionType, int state) {
        FunctionSimpleDetailVo vo = new FunctionSimpleDetailVo();
        vo.setId(id);
        vo.setFunctionCode(code);
        vo.setOwnerType(ownerType);
        vo.setOwnerId(ownerId);
        vo.setCreateBoId(createBoId);
        vo.setVersionType(versionType);
        vo.setState(state);
        return vo;
    }

    private static FunctionDetail baseDetail() {
        FunctionDetail detail = new FunctionDetail();
        detail.setCode(CODE);
        detail.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        detail.setState(FunctionDetailStateEnum.PUBLISHED.getCode());
        return detail;
    }
}
