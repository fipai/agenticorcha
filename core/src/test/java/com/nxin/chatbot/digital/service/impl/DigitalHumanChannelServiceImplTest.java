package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.dao.DigitalHumanChannelDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam.DigitalHumanChannelItem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.support.DigitalHumanChannelExtConfigSupport;
import com.nxin.chatbot.digital.support.DigitalHumanChannelFeatureSupport;
import com.nxin.chatbot.digital.vo.DigitalHumanChannelVo;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.common.entity.SysResult;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DigitalHumanChannelServiceImplTest {

    @Mock
    private DigitalHumanChannelDao digitalHumanChannelDao;
    @Mock
    private DigitalHumanDao digitalHumanDao;
    @Mock
    private BotChannelService botChannelService;
    @Mock
    private CacheManageService cacheManageService;
    @Mock
    private RedisCache redisCache;

    @InjectMocks
    private DigitalHumanChannelServiceImpl service;

    @Test
    void isRemarkValid_shouldRejectBlankOrTooShort() {
        Assertions.assertFalse(DigitalHumanChannelServiceImpl.isRemarkValid(null));
        Assertions.assertFalse(DigitalHumanChannelServiceImpl.isRemarkValid(" "));
        Assertions.assertFalse(DigitalHumanChannelServiceImpl.isRemarkValid("a"));
        Assertions.assertTrue(DigitalHumanChannelServiceImpl.isRemarkValid("日常问答"));
    }

    @Test
    void saveChannels_shouldRejectWhenRemarkMissing() {
        DigitalHuman human = new DigitalHuman();
        human.setId(10L);
        when(digitalHumanDao.selectByPrimaryKey(10L)).thenReturn(human);

        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(101L);
        botChannel.setName("测试通道");
        botChannel.setStatus(true);
        botChannel.setRemark("");
        when(botChannelService.getBotChannelCache(101L)).thenReturn(botChannel);

        DigitalHumanChannelSaveParam param = new DigitalHumanChannelSaveParam();
        DigitalHumanChannelItem item = new DigitalHumanChannelItem();
        item.setBotId(101L);
        item.setDefaultType(true);
        item.setSort(0);
        param.setChannels(List.of(item));

        SysResult<?> result = service.saveChannels(10L, param, 1L);

        Assertions.assertNotEquals(0, result.getCode());
        verify(digitalHumanChannelDao, never()).softDeleteByHumanId(anyLong(), anyLong());
    }

    @Test
    void saveChannels_shouldPersistWhenRemarkValid() {
        DigitalHuman human = new DigitalHuman();
        human.setId(10L);
        when(digitalHumanDao.selectByPrimaryKey(10L)).thenReturn(human);

        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(101L);
        botChannel.setName("测试通道");
        botChannel.setStatus(true);
        botChannel.setRemark("日常问答");
        botChannel.setRoleType((byte) 0);
        when(botChannelService.getBotChannelCache(101L)).thenReturn(botChannel);

        DigitalHumanChannelSaveParam param = new DigitalHumanChannelSaveParam();
        DigitalHumanChannelItem item = new DigitalHumanChannelItem();
        item.setBotId(101L);
        item.setDefaultType(true);
        item.setSort(0);
        param.setChannels(List.of(item));

        SysResult<?> result = service.saveChannels(10L, param, 1L);

        Assertions.assertEquals(0, result.getCode());
        verify(digitalHumanChannelDao).softDeleteByHumanId(10L, 1L);
        verify(digitalHumanChannelDao).insertSelective(any());
        verify(cacheManageService).deleteHumanCache(10L);
    }

    @Test
    void resolveDefaultBotId_shouldPreferBindingTable() {
        when(digitalHumanChannelDao.selectDefaultBotIdByHumanId(10L)).thenReturn(205L);

        Long botId = service.resolveDefaultBotId(10L, 101L);

        Assertions.assertEquals(205L, botId);
    }

    @Test
    void isBound_shouldDelegateToDao() {
        when(digitalHumanChannelDao.existsActiveBinding(10L, 101L)).thenReturn(1);

        Assertions.assertTrue(service.isBound(10L, 101L));
    }

    @Test
    void applyRouteConfig_shouldPreferBindingOverHumanCache() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setModelName("bound-model");
        binding.setAppKey("bound-key");
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        human.setModelName("default-model");
        human.setAppKey("default-key");
        human.setScenario("默认场景");
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);
        botChannel.setModelName("template-model");
        botChannel.setAppKey("template-key");
        botChannel.setScenario("模板场景");

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals("bound-model", human.getModelName());
        Assertions.assertEquals("bound-model", botChannel.getModelName());
        Assertions.assertEquals("bound-key", human.getAppKey());
        Assertions.assertEquals("bound-key", botChannel.getAppKey());
        Assertions.assertEquals("模板场景", human.getScenario());
    }

    @Test
    void applyRouteConfig_shouldApplyBindingModelType() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setModelName("bound-model");
        binding.setModelType(1);
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        human.setModelType(99);
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);
        botChannel.setModelName("template-model");

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals(1, human.getModelType());
    }

    @Test
    void applyRouteConfig_shouldClearModelTypeWhenBindingEmpty() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setModelType(null);
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        human.setModelType(99);
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals(1, human.getModelType());
    }

    @Test
    void applyRouteConfig_shouldUseBotChannelScenario() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setModelName("");
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        human.setModelName("default-model");
        human.setScenario("默认场景");
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);
        botChannel.setModelName("zxh2-model");
        botChannel.setScenario("pig_farm_assistant");

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals("zxh2-model", human.getModelName());
        Assertions.assertEquals("pig_farm_assistant", human.getScenario());
    }

    @Test
    void featureSupport_shouldEncodeAndDecode() {
        List<String> codes = List.of("lwss", "gljn", "glzs");
        String encoded = DigitalHumanChannelFeatureSupport.encode(codes);
        Assertions.assertEquals("lwss,gljn,glzs", encoded);
        Assertions.assertEquals(codes, DigitalHumanChannelFeatureSupport.decode(encoded));
    }

    @Test
    void saveChannels_shouldRejectInvalidFeatureCode() {
        DigitalHuman human = new DigitalHuman();
        human.setId(10L);
        when(digitalHumanDao.selectByPrimaryKey(10L)).thenReturn(human);

        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(101L);
        botChannel.setName("测试通道");
        botChannel.setStatus(true);
        botChannel.setRemark("日常问答");
        botChannel.setRoleType((byte) 8);
        when(botChannelService.getBotChannelCache(101L)).thenReturn(botChannel);

        DigitalHumanChannelSaveParam param = new DigitalHumanChannelSaveParam();
        DigitalHumanChannelItem item = new DigitalHumanChannelItem();
        item.setBotId(101L);
        item.setDefaultType(true);
        item.setSort(0);
        item.setModelName("openclaw");
        item.setAppKey("key");
        item.setFeatureCodes(List.of("invalid_code"));
        param.setChannels(List.of(item));

        SysResult<?> result = service.saveChannels(10L, param, 1L);

        Assertions.assertNotEquals(0, result.getCode());
        verify(digitalHumanChannelDao, never()).softDeleteByHumanId(anyLong(), anyLong());
    }

    @Test
    void extConfigSupport_shouldParseObjectJson() {
        JSONObject parsed = DigitalHumanChannelExtConfigSupport.parse("{\"code\":\"4565132\"}");
        Assertions.assertNotNull(parsed);
        Assertions.assertEquals("4565132", parsed.getString("code"));
        Assertions.assertEquals("{}", DigitalHumanChannelExtConfigSupport.normalize((String) null));
        Assertions.assertNull(DigitalHumanChannelExtConfigSupport.normalize("[1,2]"));
    }

    @Test
    void applyRouteConfig_shouldAttachFeatureCodesToBotChannel() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setFeatureCodes(List.of("lwss", "cyzl"));
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals(List.of("lwss", "cyzl"), botChannel.getChannelFeatureCodes());
    }

    @Test
    void applyRouteConfig_shouldAttachExtConfigToBotChannel() {
        DigitalHumanChannelVo binding = new DigitalHumanChannelVo();
        binding.setBotId(205L);
        binding.setExtConfig(JSONObject.parseObject("{\"code\":\"4565132\"}"));
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of(binding));

        DigitalHuman human = new DigitalHuman();
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);

        service.applyRouteConfig(10L, 205L, human, botChannel);

        Assertions.assertEquals("4565132", botChannel.getChannelExtConfig().getString("code"));
    }

    @Test
    void applyRouteConfig_shouldUseChannelTemplateWhenNoBindingRow() {
        when(redisCache.getCacheObject(RedisConstants.getDigitalHumanChannelKey(10L))).thenReturn(List.of());

        DigitalHuman human = new DigitalHuman();
        human.setModelName("default-model");
        human.setAppKey("default-key");
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(999L);
        botChannel.setModelName("skill-channel-model");
        botChannel.setAppKey("skill-channel-key");
        botChannel.setScenario("技能场景");

        service.applyRouteConfig(10L, 999L, human, botChannel);

        Assertions.assertEquals("skill-channel-model", human.getModelName());
        Assertions.assertEquals("skill-channel-key", human.getAppKey());
        Assertions.assertEquals("技能场景", human.getScenario());
    }
}
