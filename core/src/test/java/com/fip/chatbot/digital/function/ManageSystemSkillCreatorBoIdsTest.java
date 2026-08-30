package com.nxin.chatbot.digital.function;

import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManageSystemSkillCreatorBoIdsTest {

    private ArchitecturePrivilegesConfigAccessor accessorWithRootJson(String rootJson) {
        ArchitecturePrivilegesConfigAccessor accessor = new ArchitecturePrivilegesConfigAccessor();
        ReflectionTestUtils.setField(accessor, "privilegesConfigJson", rootJson);
        return accessor;
    }

    @Test
    void parseCommaSeparatedString() {
        var accessor = accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":\"10001, 10002,,x\"}}");
        assertEquals(Set.of(10001L, 10002L), accessor.readManageSystemSkillCreatorBoIds());
    }

    @Test
    void missingOrEmptyReturnsEmpty() {
        assertTrue(accessorWithRootJson("").readManageSystemSkillCreatorBoIds().isEmpty());
        assertTrue(accessorWithRootJson("{\"skillConfig\":{}}")
            .readManageSystemSkillCreatorBoIds().isEmpty());
        assertTrue(accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":\"\"}}")
            .readManageSystemSkillCreatorBoIds().isEmpty());
    }

    @Test
    void containsBoId() {
        var ids = accessorWithRootJson(
            "{\"skillConfig\":{\"manage.system.skill.creator.bo.ids\":\"10001\"}}")
            .readManageSystemSkillCreatorBoIds();
        assertTrue(ids.contains(10001L));
        assertFalse(ids.contains(999L));
    }
}
