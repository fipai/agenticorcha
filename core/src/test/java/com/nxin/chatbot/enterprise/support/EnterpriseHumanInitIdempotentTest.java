package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.enterprise.service.impl.EnterpriseHumanServiceImpl;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

/**
 * H-01：init 幂等——企业已有数字人时直接返回，不重复创建。
 */
@ExtendWith(MockitoExtension.class)
class EnterpriseHumanInitIdempotentTest {

    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private DigitalHumanDao digitalHumanDao;

    private EnterpriseHumanServiceImpl service;
    private final EnterpriseOrgContext org = new EnterpriseOrgContext(100L, 200L, null, null, null);

    @BeforeEach
    void setUp() {
        service = new EnterpriseHumanServiceImpl();
        ReflectionTestUtils.setField(service, "digitalHumanService", digitalHumanService);
        ReflectionTestUtils.setField(service, "digitalHumanDao", digitalHumanDao);
    }

    @Test
    void init_returnsExistingWithoutAdd() {
        DigitalHuman exist = new DigitalHuman();
        exist.setId(42L);
        exist.setEnterpriseId(100L);
        exist.setName("已存在");
        Mockito.when(digitalHumanDao.getDigitalHumanListCountTotal(Mockito.any())).thenReturn(1);
        Mockito.when(digitalHumanDao.getDigitalHumanList(Mockito.any())).thenReturn(List.of(exist));

        SysResult<?> result = service.init(org, "忽略覆盖名", 1L, "tester");

        Assertions.assertTrue(result.isSuccess());
        Assertions.assertEquals(exist, result.getData());
        Mockito.verify(digitalHumanService, Mockito.never()).addDigitalHuman(Mockito.any());
    }
}
