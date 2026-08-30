package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.dao.DigitalHumanChannelDao;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanChannel;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam.DigitalHumanChannelItem;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.support.DigitalHumanChannelExtConfigSupport;
import com.nxin.chatbot.digital.support.DigitalHumanChannelFeatureSupport;
import com.nxin.chatbot.digital.vo.DigitalHumanChannelVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DigitalHumanChannelServiceImpl implements DigitalHumanChannelService {

    @Resource
    private DigitalHumanChannelDao digitalHumanChannelDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private BotChannelService botChannelService;
    @Resource
    private CacheManageService cacheManageService;
    @Resource
    private RedisCache redisCache;

    @Override
    public List<DigitalHumanChannelVo> listByHumanId(Long humanId) {
        return loadFromDbAndRefreshCache(humanId);
    }

    @Override
    public List<DigitalHumanChannelVo> listPortalByHumanId(Long humanId) {
        List<DigitalHumanChannelVo> list = getCachedOrLoad(humanId);
        for (DigitalHumanChannelVo vo : list) {
            vo.setAppKey(null);
        }
        return list;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> saveChannels(Long humanId, DigitalHumanChannelSaveParam param, Long operatorBoId) {
        if (humanId == null || humanId <= 0) {
            return SysResult.fail("数字人 id 无效");
        }
        DigitalHuman exist = digitalHumanDao.selectByPrimaryKey(humanId);
        if (exist == null) {
            return SysResult.fail("数字人不存在");
        }
        if (param == null || param.getChannels() == null || param.getChannels().isEmpty()) {
            return SysResult.fail("请至少绑定一个通道");
        }

        List<DigitalHumanChannelItem> items = param.getChannels();
        int defaultCount = 0;
        Set<Long> botIds = new HashSet<>();
        for (DigitalHumanChannelItem item : items) {
            if (item.getBotId() == null || item.getBotId() <= 0) {
                return SysResult.fail("通道 id 无效");
            }
            if (!botIds.add(item.getBotId())) {
                return SysResult.fail("存在重复的通道绑定");
            }
            if (Boolean.TRUE.equals(item.getDefaultType())) {
                defaultCount++;
            }
            BotChannel botChannel = botChannelService.getBotChannelCache(item.getBotId());
            if (botChannel == null || !Boolean.TRUE.equals(botChannel.getStatus())) {
                return SysResult.fail("通道不存在或已删除：" + item.getBotId());
            }
            if (!isRemarkValid(botChannel.getRemark())) {
                String name = StringUtils.isNotBlank(botChannel.getName()) ? botChannel.getName() : String.valueOf(item.getBotId());
                return SysResult.fail("通道【" + name + "】通道描述未填写，请先在模型通道页完善通道描述");
            }
            normalizeBindingConfig(item, botChannel);
            SysResult<?> configCheck = validateBindingConfig(botChannel, item);
            if (configCheck != null) {
                return configCheck;
            }
            Set<String> invalidFeatures = new LinkedHashSet<>();
            List<String> normalizedFeatures = DigitalHumanChannelFeatureSupport.normalize(item.getFeatureCodes(), invalidFeatures);
            if (normalizedFeatures == null) {
                return SysResult.fail("通道【" + botChannel.getName() + "】存在无效功能配置：" + String.join(",", invalidFeatures));
            }
            item.setFeatureCodes(normalizedFeatures);
            String extConfigJson = DigitalHumanChannelExtConfigSupport.normalize(item.getExtConfig());
            if (extConfigJson == null) {
                return SysResult.fail("通道【" + botChannel.getName() + "】扩展配置须为合法 JSON 对象");
            }
            item.setExtConfig(JSONObject.parseObject(extConfigJson));
        }
        if (defaultCount != 1) {
            return SysResult.fail("有且仅能设置一个默认通道");
        }

        digitalHumanChannelDao.softDeleteByHumanId(humanId, operatorBoId);
        Date now = new Date();
        Long defaultBotId = null;
        DigitalHumanChannelItem defaultItem = null;
        for (DigitalHumanChannelItem item : items) {
            DigitalHumanChannel row = new DigitalHumanChannel();
            row.setHumanId(humanId);
            row.setBotId(item.getBotId());
            row.setDefaultType(Boolean.TRUE.equals(item.getDefaultType()));
            row.setSort(item.getSort() == null ? 0 : item.getSort());
            row.setModelName(StringUtils.trimToEmpty(item.getModelName()));
            row.setModelType(item.getModelType() == null ? 1 : item.getModelType());
            row.setAppKey(StringUtils.trimToEmpty(item.getAppKey()));
            row.setFeatureCodes(DigitalHumanChannelFeatureSupport.encode(item.getFeatureCodes()));
            row.setExtConfig(DigitalHumanChannelExtConfigSupport.normalize(item.getExtConfig()));
            row.setStatus(true);
            row.setCreateBy(operatorBoId);
            row.setUpdateBy(operatorBoId);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            digitalHumanChannelDao.insertSelective(row);
            if (Boolean.TRUE.equals(item.getDefaultType())) {
                defaultBotId = item.getBotId();
                defaultItem = item;
            }
        }

        syncDigitalHumanFromDefaultChannel(humanId, defaultItem, defaultBotId);
        deleteChannelCache(humanId);
        cacheManageService.deleteHumanCache(humanId);
        return SysResult.success("保存成功");
    }

    @Override
    public boolean isBound(Long humanId, Long botId) {
        if (humanId == null || botId == null || humanId <= 0 || botId <= 0) {
            return false;
        }
        return digitalHumanChannelDao.existsActiveBinding(humanId, botId) > 0;
    }

    @Override
    public Long resolveDefaultBotId(Long humanId, Long fallbackBotId) {
        if (humanId != null && humanId > 0) {
            Long fromBinding = digitalHumanChannelDao.selectDefaultBotIdByHumanId(humanId);
            if (fromBinding != null && fromBinding > 0) {
                return fromBinding;
            }
        }
        if (fallbackBotId != null && fallbackBotId > 0) {
            return fallbackBotId;
        }
        return null;
    }

    @Override
    public void deleteChannelCache(Long humanId) {
        if (humanId != null) {
            redisCache.deleteObject(RedisConstants.getDigitalHumanChannelKey(humanId));
        }
    }

    @Override
    public int countActiveByBotId(Long botId) {
        if (botId == null) {
            return 0;
        }
        return digitalHumanChannelDao.countActiveByBotId(botId);
    }

    @Override
    public void applyRouteConfig(Long humanId, Long botId, DigitalHuman human, BotChannel botChannel) {
        if (humanId == null || botId == null || human == null || botChannel == null) {
            return;
        }
        DigitalHumanChannelVo binding = null;
        for (DigitalHumanChannelVo vo : getCachedOrLoad(humanId)) {
            if (vo.getBotId() != null && vo.getBotId().equals(botId)) {
                binding = vo;
                break;
            }
        }
        applyRouteFields(human, botChannel, binding);
    }

    /**
     * 绑定级配置优先，空则回退通道模板（bot_channel），避免非默认通道仍携带 digital_human 默认通道脏数据。
     */
    private static void applyRouteFields(DigitalHuman human, BotChannel botChannel, DigitalHumanChannelVo binding) {
        String modelName = resolveRouteValue(binding == null ? null : binding.getModelName(), botChannel.getModelName());
        if (StringUtils.isNotBlank(modelName)) {
            human.setModelName(modelName);
            botChannel.setModelName(modelName);
        }
        // model_type 仅绑定级配置（无 bot_channel 模板字段）；空则默认 1-官方模型
        human.setModelType(binding == null || binding.getModelType() == null ? 1 : binding.getModelType());
        String appKey = resolveRouteValue(binding == null ? null : binding.getAppKey(), botChannel.getAppKey());
        if (StringUtils.isNotBlank(appKey)) {
            human.setAppKey(appKey);
            botChannel.setAppKey(appKey);
        }
        if (StringUtils.isNotBlank(botChannel.getScenario())) {
            human.setScenario(botChannel.getScenario().trim());
        }
        if (binding != null && binding.getRoleType() != null) {
            human.setRoleType(binding.getRoleType());
        }
        if (binding != null && binding.getFeatureCodes() != null) {
            botChannel.setChannelFeatureCodes(binding.getFeatureCodes());
        } else {
            botChannel.setChannelFeatureCodes(List.of());
        }
        if (binding != null && binding.getExtConfig() != null) {
            botChannel.setChannelExtConfig(binding.getExtConfig());
        } else {
            botChannel.setChannelExtConfig(new JSONObject());
        }
    }

    private static String resolveRouteValue(String bindingValue, String channelTemplateValue) {
        if (StringUtils.isNotBlank(bindingValue)) {
            return bindingValue.trim();
        }
        return StringUtils.isNotBlank(channelTemplateValue) ? channelTemplateValue.trim() : null;
    }

    private List<DigitalHumanChannelVo> loadFromDbAndRefreshCache(Long humanId) {
        List<DigitalHumanChannelVo> list = digitalHumanChannelDao.selectVoListByHumanId(humanId);
        if (list == null) {
            list = new ArrayList<>();
        }
        list = decorateChannelVoList(list);
        redisCache.setCacheObject(RedisConstants.getDigitalHumanChannelKey(humanId), list);
        return list;
    }

    private List<DigitalHumanChannelVo> getCachedOrLoad(Long humanId) {
        String key = RedisConstants.getDigitalHumanChannelKey(humanId);
        List<DigitalHumanChannelVo> cached = redisCache.getCacheObject(key);
        if (cached != null) {
            return decorateChannelVoList(cached);
        }
        return loadFromDbAndRefreshCache(humanId);
    }

    private List<DigitalHumanChannelVo> decorateChannelVoList(List<DigitalHumanChannelVo> list) {
        for (DigitalHumanChannelVo vo : list) {
            vo.setRemarkMissing(!isRemarkValid(vo.getRemark()));
            if (StringUtils.isNotBlank(vo.getFeatureCodesRaw())) {
                vo.setFeatureCodes(DigitalHumanChannelFeatureSupport.decode(vo.getFeatureCodesRaw()));
            } else if (vo.getFeatureCodes() == null) {
                vo.setFeatureCodes(List.of());
            }
            if (StringUtils.isNotBlank(vo.getExtConfigRaw())) {
                JSONObject extConfig = DigitalHumanChannelExtConfigSupport.parse(vo.getExtConfigRaw());
                vo.setExtConfig(extConfig == null ? new JSONObject() : extConfig);
            } else if (vo.getExtConfig() == null) {
                vo.setExtConfig(new JSONObject());
            }
            vo.setFeatureCodesRaw(null);
            vo.setExtConfigRaw(null);
        }
        return list;
    }

    public static boolean isRemarkValid(String remark) {
        if (StringUtils.isBlank(remark)) {
            return false;
        }
        String trimmed = remark.trim();
        return trimmed.length() >= 2 && trimmed.length() <= 100;
    }

    private void syncDigitalHumanFromDefaultChannel(Long humanId, DigitalHumanChannelItem defaultItem, Long defaultBotId) {
        if (defaultBotId == null || defaultItem == null) {
            return;
        }
        BotChannel botChannel = botChannelService.getBotChannelCache(defaultBotId);
        if (botChannel == null) {
            return;
        }
        DigitalHuman patch = new DigitalHuman();
        patch.setId(humanId);
        patch.setBotId(botChannel.getBotId());
        patch.setRoleType(botChannel.getRoleType());
        patch.setModelName(StringUtils.trimToEmpty(defaultItem.getModelName()));
        patch.setTemperature(botChannel.getTemperature());
        patch.setAppKey(StringUtils.trimToEmpty(defaultItem.getAppKey()));
        patch.setUpdateTime(new Date());
        digitalHumanDao.updateByPrimaryKeySelective(patch);
    }

    private void normalizeBindingConfig(DigitalHumanChannelItem item, BotChannel botChannel) {
        if (StringUtils.isBlank(item.getModelName())) {
            item.setModelName(StringUtils.defaultString(botChannel.getModelName()));
        } else {
            item.setModelName(item.getModelName().trim());
        }
        item.setModelType(item.getModelType() == null ? 1 : item.getModelType());
        if (StringUtils.isBlank(item.getAppKey())) {
            item.setAppKey(StringUtils.defaultString(botChannel.getAppKey()));
        } else {
            item.setAppKey(item.getAppKey().trim());
        }
    }

    private SysResult<?> validateBindingConfig(BotChannel botChannel, DigitalHumanChannelItem item) {
        String name = StringUtils.isNotBlank(botChannel.getName()) ? botChannel.getName() : String.valueOf(item.getBotId());
        Byte roleType = botChannel.getRoleType();
        if (roleType == null) {
            return SysResult.fail("通道【" + name + "】角色类型无效");
        }
        int role = roleType.intValue();
        if (role == 3 || role == 4 || role == 7) {
            if (StringUtils.isBlank(item.getAppKey())) {
                return SysResult.fail("通道【" + name + "】须填写 AppKey");
            }
        }
        if (role != 0 && role != 3 && role != 5) {
            if (StringUtils.isBlank(item.getModelName())) {
                return SysResult.fail("通道【" + name + "】须选择模型");
            }
        }
        return null;
    }
}
