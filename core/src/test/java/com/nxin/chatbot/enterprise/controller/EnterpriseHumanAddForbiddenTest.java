package com.nxin.chatbot.enterprise.controller;

import com.nxin.chatbot.enterprise.support.EnterpriseForbiddenException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * A-07 / H-01：企业端禁止新增数字人。
 */
class EnterpriseHumanAddForbiddenTest {

    @Test
    void addAlwaysForbidden() {
        EnterpriseHumanController controller = new EnterpriseHumanController();
        EnterpriseForbiddenException ex = Assertions.assertThrows(
            EnterpriseForbiddenException.class,
            controller::add);
        Assertions.assertTrue(ex.getMessage().contains("禁止新增"));
    }
}
