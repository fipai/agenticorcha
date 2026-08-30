package com.nxin.chatbot.digital.enums;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatasetFetchModeEnumTest {

    @Test
    void resolve_nullOrInvalid_defaultsToLegacy() {
        assertEquals(DatasetFetchModeEnum.LEGACY, DatasetFetchModeEnum.resolve(null));
        assertEquals(DatasetFetchModeEnum.LEGACY, DatasetFetchModeEnum.resolve(99));
        assertEquals(1, DatasetFetchModeEnum.resolveCode(null));
    }

    @Test
    void resolve_validCodes() {
        assertEquals(DatasetFetchModeEnum.LEGACY, DatasetFetchModeEnum.resolve(1));
        assertEquals(DatasetFetchModeEnum.DATAHUB, DatasetFetchModeEnum.resolve(2));
        assertEquals(2, DatasetFetchModeEnum.resolveCode(2));
    }

    @Test
    void validateForSave() {
        assertTrue(DatasetFetchModeEnum.validateForSave(null).isEmpty());
        assertTrue(DatasetFetchModeEnum.validateForSave(1).isEmpty());
        assertTrue(DatasetFetchModeEnum.validateForSave(2).isEmpty());
        Optional<String> invalid = DatasetFetchModeEnum.validateForSave(3);
        assertTrue(invalid.isPresent());
        assertEquals("数据集取数方式无效", invalid.get());
    }

    @Test
    void validateImmutableOnUpdate() {
        assertTrue(DatasetFetchModeEnum.validateImmutableOnUpdate(null, 1).isEmpty());
        assertTrue(DatasetFetchModeEnum.validateImmutableOnUpdate(1, 1).isEmpty());
        Optional<String> changed = DatasetFetchModeEnum.validateImmutableOnUpdate(2, 1);
        assertTrue(changed.isPresent());
        assertEquals("数据集取数方式创建后不可修改", changed.get());
    }
}
