package com.nxin.chatbot.fastchannel.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSkillResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FastChannelSkillResolverTest {

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private FunctionExternalBindingDao functionExternalBindingDao;

    @InjectMocks
    private FastChannelSkillResolver resolver;

    @Test
    void resolveSkillParam_whenBindingType2_returnsPermExternalId() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setState(0);
        when(functionDetailDao.selectByPrimaryKey(115L)).thenReturn(detail);

        FunctionExternalBinding binding = new FunctionExternalBinding();
        binding.setBindingType(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        binding.setExternalId("2604291636446306701");
        when(functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
                eq(115L), eq(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)))
                .thenReturn(List.of(binding));

        Optional<String> skillParam = resolver.resolveSkillParamByAtSkillId("115");

        assertTrue(skillParam.isPresent());
        assertEquals("perm-2604291636446306701", skillParam.get());
    }

    @Test
    void resolveSkillParam_whenNoBinding_returnsEmpty() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setState(0);
        when(functionDetailDao.selectByPrimaryKey(115L)).thenReturn(detail);
        when(functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
                eq(115L), eq(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)))
                .thenReturn(List.of());

        assertTrue(resolver.resolveSkillParamByAtSkillId("115").isEmpty());
    }
}
