package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

/**
 * ownerType=3 可启停/删除；禁止注册 UniSphere。
 */
@ExtendWith(MockitoExtension.class)
class FunctionDetailServiceImplOwnerTypeTest {

    @Mock
    private FunctionDetailDao functionDetailDao;

    @InjectMocks
    private FunctionDetailServiceImpl service;

    @Test
    void assertManageOperateAllowed_allowsEnterprise() {
        FunctionDetail detail = new FunctionDetail();
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        Optional<String> rejected = ReflectionTestUtils.invokeMethod(
            service, "assertManageOperateAllowed", detail, 1L);
        Assertions.assertNotNull(rejected);
        Assertions.assertTrue(rejected.isEmpty());
    }

    @Test
    void assertManageOperateAllowed_rejectsUnknownType() {
        FunctionDetail detail = new FunctionDetail();
        detail.setOwnerType(99);
        Optional<String> rejected = ReflectionTestUtils.invokeMethod(
            service, "assertManageOperateAllowed", detail, 1L);
        Assertions.assertEquals("数据归属类型无效", rejected.orElse(null));
    }

    @Test
    void loadFunctionDetailForUniSphereRegister_rejectsEnterprise() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(1L);
        detail.setCode("ent-skill");
        detail.setState(FunctionDetailStateEnum.PUBLISHED.getCode());
        detail.setOwnerType(ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE);
        Mockito.when(functionDetailDao.selectByPrimaryKey(1L)).thenReturn(detail);

        String[] error = new String[1];
        FunctionDetail loaded = ReflectionTestUtils.invokeMethod(
            service, "loadFunctionDetailForUniSphereRegister", 1L, error);
        Assertions.assertNull(loaded);
        Assertions.assertEquals("企业技能不注册 UniSphere", error[0]);
    }
}
