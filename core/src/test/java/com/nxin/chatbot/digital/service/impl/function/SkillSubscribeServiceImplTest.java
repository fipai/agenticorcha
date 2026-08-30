package com.nxin.chatbot.digital.service.impl.function;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.SkillSubscribeDao;
import com.nxin.chatbot.digital.dao.SkillSubscribeStatDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.SkillSubscribe;
import com.nxin.chatbot.digital.domain.function.SkillSubscribeStat;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeCommandParam;
import com.nxin.chatbot.digital.domain.param.SkillSubscribeQueryParam;
import com.nxin.chatbot.digital.enums.FunctionDetailStateEnum;
import com.nxin.chatbot.digital.vo.SkillSubscribeStatusVo;
import com.nxin.common.entity.SysResult;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SkillSubscribeServiceImplTest {

    private static final Long USER_ID = 10001L;
    private static final Long SKILL_ID = 200L;

    @Mock
    private SkillSubscribeDao skillSubscribeDao;
    @Mock
    private SkillSubscribeStatDao skillSubscribeStatDao;
    @Mock
    private FunctionDetailDao functionDetailDao;

    @InjectMocks
    private SkillSubscribeServiceImpl skillSubscribeService;

    @Test
    void subscribe_shouldIncrementDedupAndRowWhenFirstContext() {
        mockPublishedSkill();
        SkillSubscribeCommandParam param = commandParam(300L);
        when(skillSubscribeDao.selectByUniqueKey(SKILL_ID, USER_ID, 0L, 300L)).thenReturn(null);
        when(skillSubscribeDao.countActiveBySkillIdAndUserId(SKILL_ID, USER_ID)).thenReturn(0);
        when(skillSubscribeStatDao.selectBySkillId(SKILL_ID)).thenReturn(null);

        SysResult<?> result = skillSubscribeService.subscribe(USER_ID, param);

        Assertions.assertEquals(0, result.getCode());
        verify(skillSubscribeDao).insertSelective(any(SkillSubscribe.class));
        verify(skillSubscribeStatDao).insertSelective(any());
    }

    @Test
    void subscribe_shouldIncrementRowOnlyWhenUserAlreadyHasOtherContext() {
        mockPublishedSkill();
        SkillSubscribeCommandParam param = commandParam(400L);
        when(skillSubscribeDao.selectByUniqueKey(SKILL_ID, USER_ID, 0L, 400L)).thenReturn(null);
        when(skillSubscribeDao.countActiveBySkillIdAndUserId(SKILL_ID, USER_ID)).thenReturn(1);
        SkillSubscribeStat stat = new SkillSubscribeStat();
        stat.setSkillId(SKILL_ID);
        stat.setUserDedupCount(1);
        stat.setSubscribeRowCount(1);
        when(skillSubscribeStatDao.selectBySkillId(SKILL_ID)).thenReturn(stat);

        SysResult<?> result = skillSubscribeService.subscribe(USER_ID, param);

        Assertions.assertEquals(0, result.getCode());
        verify(skillSubscribeStatDao).incrementCounts(SKILL_ID, 0, 1);
    }

    @Test
    void unsubscribe_shouldDecrementDedupWhenLastContextRemoved() {
        SkillSubscribeCommandParam param = commandParam(300L);
        SkillSubscribe existing = activeRow(300L);
        when(skillSubscribeDao.selectByUniqueKey(SKILL_ID, USER_ID, 0L, 300L)).thenReturn(existing);
        when(skillSubscribeDao.countActiveBySkillIdAndUserId(SKILL_ID, USER_ID)).thenReturn(0);
        SkillSubscribeStat stat = new SkillSubscribeStat();
        stat.setSkillId(SKILL_ID);
        when(skillSubscribeStatDao.selectBySkillId(SKILL_ID)).thenReturn(stat);

        SysResult<?> result = skillSubscribeService.unsubscribe(USER_ID, param);

        Assertions.assertEquals(0, result.getCode());
        ArgumentCaptor<SkillSubscribe> captor = ArgumentCaptor.forClass(SkillSubscribe.class);
        verify(skillSubscribeDao).updateByPrimaryKeySelective(captor.capture());
        Assertions.assertEquals(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_CANCELLED, captor.getValue().getStatus());
        verify(skillSubscribeStatDao).incrementCounts(SKILL_ID, -1, -1);
    }

    @Test
    void getSubscribeStatus_shouldUseUserOnlyExistsCheck() {
        SkillSubscribeQueryParam param = new SkillSubscribeQueryParam();
        param.setSkillId(SKILL_ID);
        when(skillSubscribeDao.existsActiveUserOnly(SKILL_ID, USER_ID)).thenReturn(false);
        when(skillSubscribeDao.existsActiveAllContext(eq(SKILL_ID), eq(USER_ID), any(), any())).thenReturn(true);

        SkillSubscribeStatusVo vo = skillSubscribeService.getSubscribeStatus(USER_ID, param);

        Assertions.assertNotNull(vo.getMatchMode());
    }

    private void mockPublishedSkill() {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(SKILL_ID);
        detail.setState(FunctionDetailStateEnum.PUBLISHED.getCode());
        when(functionDetailDao.selectByPrimaryKey(SKILL_ID)).thenReturn(detail);
    }

    private SkillSubscribeCommandParam commandParam(long groupId) {
        SkillSubscribeCommandParam param = new SkillSubscribeCommandParam();
        param.setSkillId(SKILL_ID);
        param.setGroupId(groupId);
        return param;
    }

    private SkillSubscribe activeRow(long groupId) {
        SkillSubscribe row = new SkillSubscribe();
        row.setId(1L);
        row.setSkillId(SKILL_ID);
        row.setUserId(USER_ID);
        row.setEnterpriseId(0L);
        row.setGroupId(groupId);
        row.setStatus(ConstantsSystem.FUNCTION_SUBSCRIBE_STATUS_ACTIVE);
        return row;
    }
}
