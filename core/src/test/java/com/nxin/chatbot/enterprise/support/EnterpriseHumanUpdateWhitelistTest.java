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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * C-02：企业端 update 仅提交白名单字段。
 */
@ExtendWith(MockitoExtension.class)
class EnterpriseHumanUpdateWhitelistTest {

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
    void update_onlyKeepsWhitelistFields() {
        DigitalHuman exist = new DigitalHuman();
        exist.setId(9L);
        exist.setEnterpriseId(100L);
        exist.setListShow(Boolean.TRUE);
        exist.setSystemId(1);
        Mockito.when(digitalHumanDao.selectByPrimaryKey(9L)).thenReturn(exist);
        Mockito.doReturn(SysResult.success("ok"))
            .when(digitalHumanService).updateDigitalHuman(Mockito.any());

        DigitalHuman incoming = new DigitalHuman();
        incoming.setId(9L);
        incoming.setName("新名称");
        incoming.setSummary("简介");
        incoming.setGreetings("你好");
        incoming.setDefinition("人设");
        incoming.setAccountId(88L);
        incoming.setListShow(Boolean.FALSE);
        incoming.setSystemId(99);
        incoming.setMessageLink((byte) 0);
        incoming.setCaptionShow(Boolean.FALSE);

        service.update(incoming, org, 1L, "tester");

        ArgumentCaptor<DigitalHuman> captor = ArgumentCaptor.forClass(DigitalHuman.class);
        Mockito.verify(digitalHumanService).updateDigitalHuman(captor.capture());
        DigitalHuman patch = captor.getValue();
        Assertions.assertEquals("新名称", patch.getName());
        Assertions.assertEquals("简介", patch.getSummary());
        Assertions.assertEquals(88L, patch.getAccountId());
        Assertions.assertNull(patch.getListShow());
        Assertions.assertNull(patch.getSystemId());
        Assertions.assertNull(patch.getMessageLink());
        Assertions.assertNull(patch.getCaptionShow());
        Assertions.assertEquals(100L, patch.getEnterpriseId());
    }
}
