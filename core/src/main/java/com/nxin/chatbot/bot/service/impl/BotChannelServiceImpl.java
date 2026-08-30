package com.nxin.chatbot.bot.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.dao.BotChannelDao;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.digital.dao.DigitalHumanChannelDao;
import com.nxin.chatbot.digital.service.impl.DigitalHumanChannelServiceImpl;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.SysResult;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 模型通道类： 大模型/Rasa
 *
 * @author slj
 * @date 2023/08/14 10:17
 **/
@Service
public class BotChannelServiceImpl implements BotChannelService {
    public static final JSONObject CHANNEL_DEFAULT = ElasticSearchUtil.getInstance().GetRequestFormats("json/ChannelDefault.json");
    @Resource
    private BotChannelDao botChannelDao;

    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalHumanChannelDao digitalHumanChannelDao;

    /**
     * 1、管理：列表查询接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    @Override
    public SysResult<?> getBotChannelList(BotChannel botChannel) {
        int count = botChannelDao.getBotChannelListCountTotal(botChannel);
        List<BotChannel> list = new ArrayList<>();
        if (count > 0) {
            list = botChannelDao.getBotChannelList(botChannel);
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    /**
     * 2、管理：新增接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addBotChannel(BotChannel botChannel) {
        Long boId = Long.parseLong(botChannel.getParams().get("userId").toString());
        String userName = (String) botChannel.getParams().get("userName");
        //1.参数校验
        if (StringUtils.isEmpty(botChannel.getName())
                || StringUtils.isEmpty(botChannel.getDefinition())
                || StringUtils.isEmpty(botChannel.getHost())
                || StringUtils.isEmpty(botChannel.getPath())
                || null == botChannel.getRoleType()
        ) {
            return SysResult.fail("新增失败：参数不正确：name definition host path roleType 等参数不能为空");
        }
        SysResult<?> remarkCheck = validateRemark(botChannel.getRemark());
        if (remarkCheck != null) {
            return remarkCheck;
        }
        // 1.2 校验默认参数
        if (null != botChannel.getDefaultType() && botChannel.getDefaultType()) {
            //判断是否存在默认通道
            if (isHasDefaultBotChannel(null)) {
                return SysResult.fail("新增失败：默认通道已存在，不能新增默认通道！");
            }
        }
        //2.0 补充参数
        botChannel.setCreateBy(boId);
        botChannel.setUpdateBy(boId);
        botChannel.setCreateName(userName);
        botChannel.setUpdateName(userName);

        //3.0 新增
        int num = botChannelDao.insertSelective(botChannel);
        if (num == 1) {
            LoggerFactory.getLogger("business").info("用户：{}，新增模型通道：{}", boId, botChannel);
            //4.0 创建缓存
            setBotChannelCache(botChannel.getBotId());
            return SysResult.success("新增成功");
        }
        return SysResult.fail("新增失败");
    }

    /**
     * 判断是否存可以新增或修改成默认通道
     */
    private Boolean isHasDefaultBotChannel(Long id) {
        List<Long> defaultExist = getDefaultBotChannel();
        if (!defaultExist.isEmpty()) {
            if (null == id) {
                return true;
            } else {
                return !defaultExist.contains(id);
            }
        }
        return false;
    }

    /**
     *  获取所有默认通道
     * @return id列表
     */
    private List<Long> getDefaultBotChannel() {
        return botChannelDao.getDefaultBotChannel();
    }


    /**
     * 3、管理：编辑接口
     *
     * @param botChannel 模型通道参数
     * @return 模型通道
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateBotChannel(BotChannel botChannel) {
        Long boId = Long.parseLong(botChannel.getParams().get("userId").toString());
        String userName = (String) botChannel.getParams().get("userName");

        //1.参数校验
        Long botId = botChannel.getBotId();
        if (null == botId) {
            return SysResult.fail("修改失败：参数不正确：模型通道id不能为空");
        }
        //2.1校验数字人
        BotChannel exist = botChannelDao.selectByPrimaryKey(botId);

        if (null == exist) {
            return SysResult.fail("修改失败：模型通道不存在不能修改");
        }
        if (botChannel.getRemark() != null) {
            SysResult<?> remarkCheck = validateRemark(botChannel.getRemark());
            if (remarkCheck != null) {
                return remarkCheck;
            }
        }
        // 2.2 校验默认参数
//        if (null != botChannel.getDefaultType() && botChannel.getDefaultType() && !exist.getDefaultType()) {
//            //判断是否存在默认通道
//            if (isHasDefaultBotChannel(botId)) {
//                return SysResult.fail("修改失败：默认通道已存在，不能设置默认通道！");
//            }
//        }

        //3.补充参数
        botChannel.setUpdateBy(boId);
        botChannel.setUpdateName(userName);
        botChannel.setUpdateTime(new Date());
        //4.0 修改
        int num = botChannelDao.updateByPrimaryKeySelective(botChannel);
        if (num > 0) {
            LoggerFactory.getLogger("business").info("用户：{}，修改模型通道：{}", boId, botChannel);
            //5.0 修改缓存
            setBotChannelCache(botId);
            if (botChannel.getDefaultType() || exist.getDefaultType()) {
                //更新默认通道列表
                setDefaultBotChannelCache();
            }
            return SysResult.success("修改成功");
        }
        return SysResult.fail("修改失败");
    }

    /**
     * 4、管理：删除接口
     *
     * @param ids      模型通道id 列表
     * @param boId     用户id
     * @param userName 用户名
     * @return 模型通道
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteBotChannel(List<Long> ids, Long boId, String userName) {
        for (Long id : ids) {
            if (digitalHumanChannelDao.countActiveByBotId(id) > 0) {
                return SysResult.fail("删除失败：通道已被数字人绑定，请先解除绑定");
            }
        }

        //2.0 删除
        int count = botChannelDao.deleteByIds(ids, boId, userName);
        if (count > 0) {
            LoggerFactory.getLogger("business").info("用户：{}，删除模型通道：{}", boId, ids);
            //删除缓存
            deleteBotChannelCacheKeys(ids);
            return SysResult.success("删除成功");
        }
        return SysResult.fail("删除失败");

    }

    @Override
    public BotChannel getBotChannelCache(Long id) {
        BotChannel botChannel = redisCache.getCacheObject(getBotChannelCacheKey(id));
        if (null == botChannel) {
            botChannel = botChannelDao.selectByPrimaryKey(id);
            if (null != botChannel) {
                redisCache.setCacheObject(getBotChannelCacheKey(id), botChannel);
                return botChannel;
            }
        }
        return botChannel;
    }

    /**
     * 6、管理：列表查询接口 -不分页 简单返回
     *
     * @param botChannel 模型通道参数
     * @return 模型通道列表
     */
    @Override
    public SysResult<?> getBotChannelSampleList(BotChannel botChannel) {
        List<BotChannel> list = botChannelDao.getBotChannelSampleList(botChannel);
        return SysResult.success(list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateBotChannelRemark(BotChannel botChannel) {
        Long boId = Long.parseLong(botChannel.getParams().get("userId").toString());
        String userName = (String) botChannel.getParams().get("userName");
        Long botId = botChannel.getBotId();
        if (null == botId) {
            return SysResult.fail("通道 id 不能为空");
        }
        SysResult<?> remarkCheck = validateRemark(botChannel.getRemark());
        if (remarkCheck != null) {
            return remarkCheck;
        }
        BotChannel exist = botChannelDao.selectByPrimaryKey(botId);
        if (null == exist) {
            return SysResult.fail("通道不存在");
        }
        BotChannel patch = new BotChannel();
        patch.setBotId(botId);
        patch.setRemark(botChannel.getRemark().trim());
        patch.setUpdateBy(boId);
        patch.setUpdateName(userName);
        patch.setUpdateTime(new Date());
        int num = botChannelDao.updateByPrimaryKeySelective(patch);
        if (num > 0) {
            setBotChannelCache(botId);
            return SysResult.success("更新成功");
        }
        return SysResult.fail("更新失败");
    }

    private SysResult<?> validateRemark(String remark) {
        if (!DigitalHumanChannelServiceImpl.isRemarkValid(remark)) {
            return SysResult.fail("通道描述不能为空，长度须 2-100 字");
        }
        return null;
    }

    /**
     * 7、管理：获取默认通道列表
     */
    @Override
    public List<BotChannel> getDefaultBotChannelList(BotChannel botChannel) {
        List<BotChannel> list = redisCache.getCacheObject(RedisConstants.BOT_CHANNEL_DEFAULT);
        if (null == list) {
            return setDefaultBotChannelCache();
        } else {
            return list;
        }
    }

    private void setBotChannelCache(Long id) {
        redisCache.setCacheObject(getBotChannelCacheKey(id), botChannelDao.selectByPrimaryKey(id));
    }
    private List<BotChannel> setDefaultBotChannelCache() {
        List<BotChannel> list = botChannelDao.getDefaultBotChannelList();
        //自动模式(推荐)自动识别需求，选择最合适的模型
        //补充默认自动参数
//        {
//        			"name":"数字人默认模型",
//        			"definition":"自动模式(推荐)",
//        			"remark":"自动识别需求，选择最合适的模型",
//        			"botId":"0",
//        }
        list.addFirst(JSONObject.parseObject(CHANNEL_DEFAULT.toJSONString(), BotChannel.class));
        redisCache.setCacheObject(RedisConstants.BOT_CHANNEL_DEFAULT, list,180, TimeUnit.DAYS);
        return list;
    }

    private void deleteBotChannelCacheKeys(List<Long> ids) {
        redisCache.deleteObject(getBotChannelCacheKeys(ids));
    }

    private String getBotChannelCacheKey(Long id) {
        return RedisConstants.BOT_CHANNEL + id;
    }

    private List<String> getBotChannelCacheKeys(List<Long> ids) {
        List<String> keys = new ArrayList<>(ids.size());
        for (Long id : ids) {
            keys.add(getBotChannelCacheKey(id));
        }
        return keys;
    }
}
