package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.vo.FunctionStandardSkillDescRowVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserGeneralSkillsResolverImplTest {

    @Mock
    private FunctionAIBrainService functionAIBrainService;

    @Mock
    private FunctionDetailDao functionDetailDao;

    @Mock
    private RedisCache redisCache;

    @InjectMocks
    private UserGeneralSkillsResolverImpl resolver;

    @Test
    void resolveDescriptionMap_filtersStandardWithDescriptionAndMergesByEnglishName() {
        Set<Long> ids = new LinkedHashSet<>(List.of(1L, 2L));
        when(functionAIBrainService.getPortalGeneralSkillsFunctionIds(100L, 200L, null, null, true,
            FunctionVersionTypeEnum.STANDARD.getCode())).thenReturn(ids);
        when(redisCache.multiGetCacheObject(anyList())).thenReturn(cacheMissList(2));

        FunctionStandardSkillDescRowVo systemRow = row(1L, "same-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            FunctionVersionTypeEnum.STANDARD.getCode(), "系统描述");
        FunctionStandardSkillDescRowVo userRow = row(2L, "same-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_USER,
            FunctionVersionTypeEnum.STANDARD.getCode(), "用户描述");
        when(functionDetailDao.selectStandardSkillDescRowsByFunctionIds(anyList()))
            .thenReturn(List.of(systemRow, userRow));

        Map<String, String> map = resolver.resolveDescriptionMap(100L, 200L, null, null, null);

        assertEquals(1, map.size());
        assertEquals("用户描述", map.get("same-skill"));
    }

    @Test
    void resolveDescriptionMap_skipsNonStandardOrBlankDescription() {
        when(functionAIBrainService.getPortalGeneralSkillsFunctionIds(1L, 2L, null, false, true,
            FunctionVersionTypeEnum.STANDARD.getCode()))
            .thenReturn(Set.of(10L, 11L));
        when(redisCache.multiGetCacheObject(anyList())).thenReturn(cacheMissList(2));

        FunctionStandardSkillDescRowVo legacy = row(10L, "legacy-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            FunctionVersionTypeEnum.LEGACY.getCode(), "不应返回");
        FunctionStandardSkillDescRowVo emptyDesc = row(11L, "empty-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            FunctionVersionTypeEnum.STANDARD.getCode(), "  ");
        when(functionDetailDao.selectStandardSkillDescRowsByFunctionIds(anyList()))
            .thenReturn(List.of(legacy, emptyDesc));

        Map<String, String> map = resolver.resolveDescriptionMap(1L, 2L, null, null, false);

        assertTrue(map.isEmpty());
    }

    @Test
    void resolveDescriptionMap_legacySameEnglishNameDoesNotBlockStandard() {
        when(functionAIBrainService.getPortalGeneralSkillsFunctionIds(1L, 2L, null, false, true,
            FunctionVersionTypeEnum.STANDARD.getCode()))
            .thenReturn(Set.of(10L, 11L));
        when(redisCache.multiGetCacheObject(anyList())).thenReturn(cacheMissList(2));

        FunctionStandardSkillDescRowVo legacy = row(10L, "shared-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            FunctionVersionTypeEnum.LEGACY.getCode(), "兼容版描述");
        FunctionStandardSkillDescRowVo standard = row(11L, "shared-skill", ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM,
            FunctionVersionTypeEnum.STANDARD.getCode(), "标准版描述");
        when(functionDetailDao.selectStandardSkillDescRowsByFunctionIds(anyList()))
            .thenReturn(List.of(legacy, standard));

        Map<String, String> map = resolver.resolveDescriptionMap(1L, 2L, null, null, false);

        assertEquals(1, map.size());
        assertEquals("标准版描述", map.get("shared-skill"));
    }

    private static FunctionStandardSkillDescRowVo row(Long id, String englishName, int ownerType, int versionType,
                                                      String description) {
        FunctionStandardSkillDescRowVo row = new FunctionStandardSkillDescRowVo();
        row.setFunctionId(id);
        row.setEnglishName(englishName);
        row.setOwnerType(ownerType);
        row.setVersionType(versionType);
        row.setSkillMdDescription(description);
        return row;
    }

    private static List<Object> cacheMissList(int size) {
        List<Object> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(null);
        }
        return list;
    }
}
