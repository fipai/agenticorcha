package com.nxin.chatbot.user.service.impl;

import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.dao.CommandDao;
import com.nxin.chatbot.digital.dao.CommandGroupDao;
import com.nxin.chatbot.digital.dao.DigitalHumanCommandGroupDao;
import com.nxin.chatbot.digital.domain.*;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.chatbot.user.dao.UserCardConfigDao;
import com.nxin.chatbot.user.domain.UserCardConfig;
import com.nxin.chatbot.user.domain.param.UserCardConfigVoParam;
import com.nxin.chatbot.user.service.UserCardConfigService;
import com.nxin.chatbot.user.utils.CardConfigUtil;
import com.nxin.chatbot.user.vo.UserCardConfigVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;


/**
 * @Description: 用户卡片设置
 * @Author: wenyongyuan
 * @Date: 2025/5/7
 **/
@Service
@Slf4j
public class UserCardConfigServiceImpl implements UserCardConfigService {

    @Lazy
    @Resource
    private RedisService redisService;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private CommandDao commandDao;
    @Resource
    private UserCardConfigDao userCardConfigDao;
    @Resource
    private DigitalHumanCommandGroupDao digitalHumanCommandGroupDao;
    @Resource
    private CommandGroupDao commandGroupDao;




    @Override
    public List<UserCardConfigVo> selectPortalUserSelectedCardList(String humanCode, Long userId) {
        if (StringUtils.isBlank(humanCode)) {
            return new ArrayList<>();
        }
        // 用户id为空返回默认全部的
        if (null == userId) {
            log.warn("查询用户card列表，userId为空, 返回默认的所有 humanCode:[{}]", humanCode);
            return selectHumanAllCardConfig(humanCode);
        }else {
            // 缓存key
            String cacheKey = RedisConstants.USER_CARD_LIST + humanCode + ":" + userId;
            List<UserCardConfigVo> cacheList = redisService.listGet(cacheKey, 0, -1);
            if (!CollectionUtils.isEmpty(cacheList)) {
                return cacheList;
            }
            // 查询下用户是否配置了 如果没有配置 默认显示所有
            List<UserCardConfig> userConfigList = userCardConfigDao.selectUserConfigList(userId, humanCode);
            if (CollectionUtils.isEmpty(userConfigList)) {
                log.warn("查询用户card列表，用户没有配置, 返回默认的所有 humanCode:[{}],userId:[{}]", humanCode, userId);
                return selectHumanAllCardConfig(humanCode);
            }
            List<UserCardConfigVo> commandCardList = getUserSelectedCommandCardList(humanCode, userConfigList, userId);
            if (CollectionUtils.isEmpty(commandCardList)) {
                log.warn("查询用户选中的card为空 humanCode:[{}],userId:[{}]", humanCode, userId);
                return Collections.emptyList();
            }
            redisService.remove(cacheKey);
            redisService.listAllAdd(cacheKey, commandCardList.toArray());
            redisService.expire(cacheKey, 15L, TimeUnit.DAYS);
            return commandCardList;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateUserCardConfig(UserCardConfigVoParam param) {
        List<Long> userSelectCardList = param.getUserSelectCardList();
        String humanCode = param.getHumanCode();
        Long userId = param.getUserId();
        DigitalHuman portalDigitalHumanByCode = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
        if (null  == portalDigitalHumanByCode){
            log.warn("数字人：【{}】不存在", humanCode);
            return SysResult.fail("数字人不存在");
        }
        List<UserCardConfigVo> allCardList = selectHumanAllCardConfig(humanCode);
        if (CollectionUtils.isEmpty(allCardList)){
          log.warn("数字人：【{}】的卡片配置为空", humanCode);
          return SysResult.fail("数字人的卡片配置为空");
        }
        Long humanId = portalDigitalHumanByCode.getId();
        // 先删除所有的
        int i = userCardConfigDao.deleteByHumanCodeAndUserId(userId, humanCode);
        log.info("deleteByHumanCodeAndUserId() userId:【{}】,humanCode:【{}】, num:【{}】", userId, humanCode, i);
        List<UserCardConfig> addConfiList = new ArrayList<>();
        if (CollectionUtils.isEmpty(userSelectCardList)) {
            log.warn("更新用户card列表，用户选中的卡片列表为空,把现在数字人的所有的标记为删除 param:【{}】", param);
            for (int i1 = 0; i1 < allCardList.size(); i1++) {
                UserCardConfigVo configVo = allCardList.get(i1);
                UserCardConfig userCardConfig = assembleRemoveConfig(userId, configVo, humanId, humanCode);
                addConfiList.add(userCardConfig);
            }
        }else {
            HashMap<Long, Boolean> selectMap = new HashMap<>();
            for (int i1 = 0; i1 < userSelectCardList.size(); i1++) {
                Long businessId = userSelectCardList.get(i1);
                // 组map
                selectMap.put(businessId, true);
                // 添加元素
                UserCardConfig userCardConfig = assembleSelectedConfig(userId, businessId, humanId, humanCode, i1);
                addConfiList.add(userCardConfig);
            }
            // 从所有的里面过滤没有选中的
            List<UserCardConfigVo> removeConfigList = allCardList.stream().filter(item -> !selectMap.containsKey(item.getBusinessId())).toList();
            if (!CollectionUtils.isEmpty(removeConfigList)){
                for (UserCardConfigVo configVo : removeConfigList) {
                    UserCardConfig userCardConfig = assembleRemoveConfig(userId, configVo, humanId, humanCode);
                    addConfiList.add(userCardConfig);
                }
            }
        }
        // 批量添加
        userCardConfigDao.insertBatchSelective(addConfiList);
        // 删除缓存
        String cacheKey = RedisConstants.USER_CARD_LIST + humanCode + ":" + userId;
        redisService.remove(cacheKey);
        return SysResult.success(0,"编辑成功", true);
    }

    @NotNull
    private static UserCardConfig assembleSelectedConfig(Long userId, Long businessId, Long humanId, String humanCode, int i1) {
        UserCardConfig userCardConfig = new UserCardConfig();
        userCardConfig.setUserId(userId);
        userCardConfig.setBusinessId(businessId);
        userCardConfig.setHumanId(humanId);
        userCardConfig.setHumanCode(humanCode);
        userCardConfig.setUserSelected(true);
        // 注意这里的顺序是用户传入的顺序
        userCardConfig.setSort(i1);
        return userCardConfig;
    }

    @NotNull
    private static UserCardConfig assembleRemoveConfig(Long userId, UserCardConfigVo configVo, Long humanId, String humanCode) {
        UserCardConfig userCardConfig = new UserCardConfig();
        userCardConfig.setUserId(userId);
        userCardConfig.setBusinessId(configVo.getBusinessId());
        userCardConfig.setHumanId(humanId);
        userCardConfig.setHumanCode(humanCode);
        userCardConfig.setUserSelected(false);
        userCardConfig.setSort(configVo.getSort());
        return userCardConfig;
    }

    @Override
    public SysResult<?> removeUserCardConfig(UserCardConfig param) {
        String humanCode = param.getHumanCode();
        Long userId = param.getUserId();
        DigitalHuman portalDigitalHumanByCode = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
        if (null == portalDigitalHumanByCode) {
            log.warn("数字人：【{}】不存在", humanCode);
            return SysResult.fail("数字人不存在");
        }
        Long humanId = portalDigitalHumanByCode.getId();
        UserCardConfig userCardConfig = userCardConfigDao.selectUserConfig(param);
        // 删除缓存
        String cacheKey = RedisConstants.USER_CARD_LIST + humanCode + ":" + userId;
        if (null == userCardConfig) {
            // 校验下是否存在
            CommandGroup commandGroup = commandGroupDao.selectByPrimaryKey(param.getBusinessId());
            if (null  == commandGroup){
                log.warn("移除的分类不存在,param:【{}】", param);
                return SysResult.fail("分类不存在!");
            }
            log.info("要移除的card config 不存在，直接添加为已删除， param：【{}】", param);
            param.setHumanId(humanId);
            param.setUserSelected(false);
            param.setSort(commandGroup.getSort());
            userCardConfigDao.insertSelective(param);
        } else {
            param.setId(userCardConfig.getId());
            param.setUserSelected(false);
            userCardConfigDao.updateByPrimaryKeySelective(param);
        }
        redisService.remove(cacheKey);
        return SysResult.success(0,"移除成功", true);
    }

    @Override
    public List<UserCardConfigVo> selectHumanAllCardConfig(String humanCode) {
        String cacheKey = RedisConstants.HUMAN_DEFAULT_CARD_LIST + humanCode;
        List<UserCardConfigVo> objects = redisService.listGet(cacheKey, 0, -1);
        if (!CollectionUtils.isEmpty(objects)) {
            return objects;
        }
        // 查询所有的分类
        List<DigitalHumanCommandGroup> humanCommandGroupList = digitalHumanCommandGroupDao.selectCommandGroupListByHumanCode(humanCode, 2);
        if (CollectionUtils.isEmpty(humanCommandGroupList)) {
            log.warn("数字人：[{}]没有配置指令分类", humanCode);
            return Collections.emptyList();
        }
        List<Long> groupIdList = new ArrayList<>(humanCommandGroupList.stream().map(DigitalHumanCommandGroupKey::getGroupId).distinct().toList());
        List<CommandVo> voList = commandDao.selectByGroupIdList(groupIdList);
        // 查询所有的附属数字人
        List<DigitalHuman> allAffiliateList = digitalHumanService.getHumanAllAffiliate(humanCode);
        // 顺序
        Map<Long, List<CommandVo>> map = voList.stream().collect(Collectors.groupingBy(CommandVo::getGroupId, LinkedHashMap::new, Collectors.toList()));
        redisService.remove(cacheKey);
        List<UserCardConfigVo> resultList = new ArrayList<>();
        for (DigitalHumanCommandGroup digitalHumanCommandGroup : humanCommandGroupList) {
            Long groupId = digitalHumanCommandGroup.getGroupId();
            Integer sort = digitalHumanCommandGroup.getSort();
            Integer groupPropertyType = digitalHumanCommandGroup.getPropertyType();
            // 附属数字人类型
            if (groupPropertyType != null && groupPropertyType == 2) {
                UserCardConfigVo configVo = CardConfigUtil.assembleAffiliateCardVoItem(digitalHumanCommandGroup, allAffiliateList,  sort,  true);
                if (null  == configVo) {
                    continue;
                }
                resultList.add(configVo);
            } else {
                List<CommandVo> value = map.get(groupId);
                if (CollectionUtils.isEmpty(value)) {
                    log.warn("分组：【{}】不存在！", groupId);
                    continue;
                }
                UserCardConfigVo configVo = CardConfigUtil.assembleCommandCardVoItem(digitalHumanCommandGroup, value, sort, true, groupPropertyType);
                if (null == configVo) {
                    continue;
                }
                resultList.add(configVo);
            }
        }
        if (CollectionUtils.isEmpty(resultList)) {
            log.warn("查询用户card列表，列表为空, humanCode:[{}]", humanCode);
            return Collections.emptyList();
        }
        resultList.sort(Comparator.comparingInt(o -> o.getSort() != null ? o.getSort() : 0));
        redisService.listAllAdd(cacheKey, resultList.toArray());
        redisService.expire(cacheKey, 15L, TimeUnit.DAYS);
        return resultList;
    }

    /**
     * 指令列表
     * @param humanCode
     * @param userConfigList
     * @return
     */
    private List<UserCardConfigVo> getUserSelectedCommandCardList(String humanCode, List<UserCardConfig> userConfigList, Long userId) {
        if (CollectionUtils.isEmpty(userConfigList)) {
            log.warn("查询用户:[{}]选中的card列表配置为空, humanCode:[{}]", userId,humanCode);
            throw new RuntimeException("查询用户选中的card列表配置为空");
        }
        List<UserCardConfigVo> resultList = new ArrayList<>();
        // 查询所有的分类
        List<DigitalHumanCommandGroup> humanCommandGroupList = digitalHumanCommandGroupDao.selectCommandGroupListByHumanCode(humanCode, 2);
        if (!CollectionUtils.isEmpty(humanCommandGroupList)) {
            log.warn("数字人：[{}]配置了指令分类", humanCode);
            List<Long> groupIdList = new ArrayList<>(humanCommandGroupList.stream().map(DigitalHumanCommandGroupKey::getGroupId).distinct().toList());
            // 根据分类列表查询指令
            List<CommandVo> voList = commandDao.selectByGroupIdList(groupIdList);
            // 用户已经配置的指令分类
            List<UserCardConfig> userSelectedCommandList = userConfigList.stream().filter(item -> item.getUserSelected() != null && item.getUserSelected()).toList();
            List<UserCardConfig> userRemoveCommandList = userConfigList.stream().filter(item ->  item.getUserSelected() != null && !item.getUserSelected()).toList();
            // 需要移除的不为空
            if (!CollectionUtils.isEmpty(userRemoveCommandList)){
                List<Long> removeGroupIdList = userRemoveCommandList.stream().map(UserCardConfig::getBusinessId).distinct().toList();
                humanCommandGroupList.removeIf(item -> removeGroupIdList.contains(item.getGroupId()));
                voList.removeIf(item -> removeGroupIdList.contains(item.getGroupId()));
                groupIdList.removeIf(removeGroupIdList::contains);
            }
            if (CollectionUtils.isEmpty(groupIdList)) {
                log.info("用户：【{}】数字人：[{}]过滤掉已经移除的之后列表为空",userId, humanCode);
                return Collections.emptyList();
            }
            // 用户绑定的指令分类配置
            HashMap<Long, UserCardConfig> commandConfigMap = new HashMap<>();
            // 已选中的不为空
            if (!CollectionUtils.isEmpty(userSelectedCommandList)) {
                userSelectedCommandList.forEach(item -> {
                    commandConfigMap.put(item.getBusinessId(), item);
                });
            }
            // 查询附属数字人列表
            List<DigitalHuman> allAffiliateList = digitalHumanService.getHumanAllAffiliate(humanCode);
            // 组装结果（注意顺序）
            Map<Long, List<CommandVo>> map = voList.stream().collect(Collectors.groupingBy(CommandVo::getGroupId, Collectors.toList()));
            for (DigitalHumanCommandGroup digitalHumanCommandGroup : humanCommandGroupList) {
                Long groupId = digitalHumanCommandGroup.getGroupId();
                Integer propertyType = digitalHumanCommandGroup.getPropertyType();
                Integer sort;
                UserCardConfig userCardConfig = commandConfigMap.get(groupId);
                if (userCardConfig != null) {
                    sort = userCardConfig.getSort();
                } else {
                    sort = digitalHumanCommandGroup.getSort();
                }
                if (propertyType != null && propertyType == 2) {
                    // 附属数字人
                    UserCardConfigVo configVo = CardConfigUtil.assembleAffiliateCardVoItem(digitalHumanCommandGroup, allAffiliateList, sort, true);
                    if (null  == configVo){
                        continue;
                    }
                    resultList.add(configVo);
                }else {
                    List<CommandVo> value = map.get(groupId);
                    if (CollectionUtils.isEmpty(value)) {
                        log.warn("分组：【{}】不存在！", groupId);
                        continue;
                    }
                    UserCardConfigVo configVo = CardConfigUtil.assembleCommandCardVoItem(digitalHumanCommandGroup, value, sort, true, propertyType);
                    if (null  == configVo){
                        continue;
                    }
                    resultList.add(configVo);
                }
            }
            resultList.sort(Comparator.comparingInt(o -> o.getSort()!= null? o.getSort() : 0));
        } else {
            log.warn("数字人：[{}]没有配置指令分类", humanCode);
        }
        return resultList;
    }


}
