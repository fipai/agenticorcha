package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.cache.CommandCacheService;
import com.nxin.chatbot.digital.dao.CommandDao;
import com.nxin.chatbot.digital.dao.CommandGroupDao;
import com.nxin.chatbot.digital.dao.DigitalHumanCommandGroupDao;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.domain.DigitalHumanCommandGroup;
import com.nxin.chatbot.digital.dto.CommandGroupDto;
import com.nxin.chatbot.digital.enums.DigitalCommandTypeEnum;
import com.nxin.chatbot.digital.service.AsyncCommandService;
import com.nxin.chatbot.digital.service.CommandService;
import com.nxin.chatbot.digital.vo.CommandAiBrainRequest;
import com.nxin.chatbot.digital.vo.CommandParam;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import com.nxin.chatbot.user.utils.CardConfigUtil;
import com.nxin.chatbot.user.vo.UserCardConfigVo;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @Description: 指令service
 * @Author: wenyongyuan
 * @Date: 2023/8/14
 **/
@Service
@Slf4j
public class CommandServiceImpl implements CommandService {

    @Value("${command.ai-brain.custom-command-group-id:0}")
    private Long aiBrainCustomGroupId;

    @Resource
    private CommandGroupDao commandGroupDao;
    @Resource
    private CommandDao commandDao;
    @Lazy
    @Resource
    private RedisService redisService;
    @Resource
    @Lazy
    private AsyncCommandService asyncCommandService;
    @Resource
    private CommandCacheService commandCache;
    @Resource
    private DigitalHumanCommandGroupDao digitalHumanCommandGroupDao;

    @Override
    public SysResult<?> addGroup(Long userId, CommandGroup commandGroup) {
        String name = commandGroup.getName();
        if (StringUtils.isBlank(name) || name.length() > 10) {
            return SysResult.fail("名称不能为空并且长度不能大于10！");
        }
        CommandGroup selectByName = commandGroupDao.selectByName(name);
        if (selectByName != null) {
            return SysResult.fail("名称不能重复！");
        }
        commandGroup.setCreateBy(userId);
        commandGroup.setUpdateBy(userId);
        commandGroupDao.insertSelective(commandGroup);
        commandCache.deleteAllGroupCache();
        return SysResult.success();
    }

    @Override
    public SysResult<?> updateGroup(Long userId, CommandGroup commandGroup) {
        String name = commandGroup.getName();
        if (StringUtils.isBlank(name) || name.length() > 10) {
            return SysResult.fail("名称不能为空并且长度不能大于10！");
        }
        Long groupId = commandGroup.getGroupId();
        CommandGroup selectByPrimaryKey = commandGroupDao.selectByPrimaryKey(groupId);
        if (null == selectByPrimaryKey) {
            log.warn("通过：【{}】查询的分类为空！", groupId);
            return SysResult.fail("该分类不存在！");
        }
        CommandGroup selectByName = commandGroupDao.selectByName(commandGroup.getName());
        if (selectByName != null && !selectByName.getGroupId().equals(groupId)) {
            log.warn("名称：【{}】已存在，groupId:【{}】", name, selectByName.getGroupId());
            return SysResult.fail("名称已存在");
        }
        commandGroup.setUpdateBy(userId);
        commandGroup.setUpdateTime(new Date());
        commandGroupDao.updateByPrimaryKeySelective(commandGroup);
        commandCache.deleteAllGroupCache();
        commandCache.deleteSingleGroupCache(groupId);
        return SysResult.success();
    }


    @Override
    public SysResult<?> deleteGroup(Long userId, Long groupId) {
        CommandGroup selectByPrimaryKey = commandGroupDao.selectByPrimaryKey(groupId);
        if (null == selectByPrimaryKey) {
            log.warn("通过：【{}】查询的分类为空！", groupId);
            return SysResult.fail("该分类不存在！");
        }
        // 查询是否有关联指令分类
        int amount = commandDao.selectAmountByGroupId(groupId);
        if (amount > 0) {
            log.warn("指令分类：【{}】关联了数字人数量为：【{}】不能删除！", groupId, amount);
            return SysResult.fail("该指令分类关联了数字人，不能删除！");
        }
        commandGroupDao.deleteByPrimaryKey(groupId);
        commandCache.deleteAllGroupCache();
        commandCache.deleteSingleGroupCache(groupId);
        return SysResult.success();
    }

    @Override
    public SysResult<?> selectGroupList(Long userId, CommandGroup commandGroup) {
        List<CommandGroup> commandGroups = commandGroupDao.selectList(commandGroup);
        return SysResult.success(commandGroups);
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> add(Long userId, String userName, Command command) {
        command.setCreateBy(userId);
        command.setCreateName(userName);
        command.setUpdateBy(userId);
        command.setUpdateName(userName);
        Long groupId = command.getGroupId();
        CommandGroup groupById = commandGroupDao.selectByPrimaryKey(groupId);
        if (null == groupById) {
            log.warn("指令关联的分类：【{}】不存在！", groupId);
            return SysResult.fail("指令关联的分类不存在！");
        }
        fillCommandTypeFromGroup(command, groupById);
        commandDao.insertSelective(command);
        commandCache.deleteSingleGroupCache(groupId);
        commandCache.deleteAllCommandCache();
        return SysResult.success();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> update(Long userId, String userName, Command command) {
        command.setUpdateBy(userId);
        command.setUpdateName(userName);
        Long groupId = command.getGroupId();
        CommandGroup groupById = commandGroupDao.selectByPrimaryKey(groupId);
        if (null == groupById) {
            log.warn("指令关联的分类：【{}】不存在！", groupId);
            return SysResult.fail("指令关联的分类不存在！");
        }
        fillCommandTypeFromGroup(command, groupById);
        Command selectCommand = commandDao.selectByPrimaryKey(command.getId());
        if (null == selectCommand) {
            log.warn("指令：【{}】不存在！", command.getId());
            return SysResult.fail("指令不存在！");
        }
        command.setUpdateTime(new Date());
        commandDao.updateByPrimaryKeySelective(command);
        commandCache.deleteSingleGroupCache(selectCommand.getGroupId());
        commandCache.deleteAllCommandCache();
        return SysResult.success();
    }

    @Override
    public SysResult<?> delete(Long userId, Long commandId) {
        Command selectCommand = commandDao.selectByPrimaryKey(commandId);
        if (null == selectCommand) {
            log.warn("指令：【{}】不存在！", commandId);
            return SysResult.fail("指令不存在！");
        }
        commandDao.invalid(commandId);
        commandCache.deleteSingleGroupCache(selectCommand.getGroupId());
        commandCache.deleteAllCommandCache();
        return SysResult.success("删除成功！");
    }

    /**
     * 企业端表单只选分类、不传业务类型；未传时按所属分类补全，避免校验失败或入库空值。
     */
    private void fillCommandTypeFromGroup(Command command, CommandGroup group) {
        if (command == null || command.getCommandType() != null || group == null) {
            return;
        }
        command.setCommandType(DigitalCommandTypeEnum.orCommon(group.getCommandType()));
    }

    @Override
    public SysResult<?> selectPageList(Long userId, ManageCommandParam manageCommandParam) {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 0);
        jsonObject.put("list", Collections.emptyList());
        int amount = commandDao.selectAmount(manageCommandParam);
        if (amount < 1) {
            return SysResult.success(jsonObject);
        }
        jsonObject.put("total", amount);
        jsonObject.put("list", commandDao.selectPageList(manageCommandParam));
        return SysResult.success(jsonObject);
    }

    @Override
    public SysResult<?> selectCommandGroupJsonList(Long userId, Integer commandType) {
        CommandGroup commandGroup = new CommandGroup();
        commandGroup.setCommandType(commandType);
        List<CommandGroup> commandGroupList = commandGroupDao.selectList(commandGroup);
        if (CollectionUtils.isEmpty(commandGroupList)) {
            return SysResult.success(new ArrayList<>());
        }
        ArrayList<JSONObject> resultList = new ArrayList<>();
        for (CommandGroup group : commandGroupList) {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("code", group.getGroupId());
            jsonObject.put("name", group.getName());
            resultList.add(jsonObject);
        }
        return SysResult.success(resultList);
    }

    @Override
    public SysResult<?> selectCommonCommandMatchList(Long userId, Command command) {
        List<Command> commandList = commandDao.selectCommonCommandMatchList(command);
        return SysResult.success(commandList);
    }

    @Override
    public SysResult<?> selectListByGroupId(Long userId, Long groupId) {
        if (null == groupId) {
            String key = RedisConstants.COMMAND_ALL_LIST;
            Set<Object> objects = redisService.zSetReverseGet(key, 0, -1);
            if (!CollectionUtils.isEmpty(objects)) {
                return SysResult.success(objects);
            }
            List<Command> commandList = commandDao.selectCommonCommandMatchList(new Command());
            if (!CollectionUtils.isEmpty(commandList)) {
                redisService.remove(key);
                for (Command command : commandList) {
                    redisService.zSetAdd(key, command, command.getUseNum());
                }
            }
            return SysResult.success(commandList);
        } else {
            String key = RedisConstants.COMMAND_LIST_BY_GROUP_ID + groupId;
            Set<Object> objects = redisService.zSetReverseGet(key, 0, -1);
            if (!CollectionUtils.isEmpty(objects)) {
                return SysResult.success(objects);
            }
            Command paramsCommand = new Command();
            paramsCommand.setGroupId(groupId);
            List<Command> commandList = commandDao.selectCommonCommandMatchList(paramsCommand);
            if (!CollectionUtils.isEmpty(commandList)) {
                redisService.remove(key);
                for (Command command : commandList) {
                    redisService.zSetAdd(key, command, command.getUseNum());
                }
            }
            return SysResult.success(commandList);
        }
    }



    @Override
    public SysResult<?> selectHumanCommendList(CommandParam commandParam) {
        Long humanId = commandParam.getHumanId();
        if (null == humanId){
            return SysResult.fail("数字人Id为空！");
        }
        List<CommandGroup> commandGroupList = commandParam.getCommandGroupList();
        if (CollectionUtils.isEmpty(commandGroupList)) {
            log.warn("指令分类列表为空！humanId:【{}】", humanId);
            return SysResult.success(new ArrayList<>());
        }
        String cacheKey = RedisConstants.COMMAND_LIST_BY_HUMAN_ID + humanId;
        int startIndex = commandParam.getStartIndex();
        int endIndex = commandParam.getEndIndex();
        Set<Object> objects = redisService.zSetReverseGet(cacheKey, startIndex, endIndex);
        if (!CollectionUtils.isEmpty(objects)) {
            return SysResult.success(objects);
        }
        List<Command> commandList = commandDao.selectHumanCommandList(humanId);
        if (!CollectionUtils.isEmpty(commandList)) {
            // 避免描述重复
            commandList = commandList.stream().collect(Collectors.toMap(Command::getSummary, p -> p, (p1, p2) -> p1)).values().stream().toList();
            redisService.remove(cacheKey);
            for (Command command : commandList) {
                redisService.zSetAdd(cacheKey, command, command.getUseNum());
            }
            objects = redisService.zSetReverseGet(cacheKey, startIndex, endIndex);
        }
        return SysResult.success(objects);

    }


    @Override
    public SysResult<?> selectListByGroupIdsStr(Long userId, CommandParam commandParam) {
        String groupIdsStr = commandParam.getGroupIdStr();
        if (StringUtils.isBlank(groupIdsStr)) {
            return SysResult.success(Collections.emptyList());
        }
        int startIndex = commandParam.getStartIndex();
        int endIndex = commandParam.getEndIndex();
        if (StringUtils.isBlank(groupIdsStr) || "0".equals(groupIdsStr)){
            String key = RedisConstants.COMMAND_ALL_LIST;
            Set<Object> objects = redisService.zSetReverseGet(key, startIndex, endIndex);
            if (!CollectionUtils.isEmpty(objects)) {
                return SysResult.success(objects);
            }
            List<Command> commandList = commandDao.selectCommonCommandMatchList(new Command());
            if (!CollectionUtils.isEmpty(commandList)) {
                redisService.remove(key);
                for (Command command : commandList) {
                    redisService.zSetAdd(key, command, command.getUseNum());
                }
            }
            return SysResult.success(commandList);
        } else {
            String[] split = groupIdsStr.split(",");
            Arrays.sort(split);
            StringBuilder cacheKey = new StringBuilder();
            for (String s : split) {
                cacheKey.append(RedisConstants.COMMAND_GROUP_PREFIX).append(s);
            }
            log.info("拼接后的缓存key:【{}】", cacheKey.toString());
            String key = RedisConstants.COMMAND_LIST_BY_GROUP_ID_WITH_GROUP + cacheKey;
            Set<Object> objects = redisService.zSetReverseGet(key, startIndex, endIndex);
            if (!CollectionUtils.isEmpty(objects)) {
                return SysResult.success(objects);
            }
            List<Command> commandList = commandDao.batchSelectMatchList(split);
            if (!CollectionUtils.isEmpty(commandList)) {
                redisService.remove(key);
                for (Command command : commandList) {
                    redisService.zSetAdd(key, command, command.getUseNum());
                }
            }
            return SysResult.success(commandList);
        }

    }

    @Override
    public SysResult<?> updateUseNum(Long userId, Long commandId) {
        if (null == commandId) {
            return SysResult.fail("指令Id为空！");
        }
        asyncCommandService.addUseNum(commandId);
        return SysResult.success();
    }

    @Override
    public SysResult<?> selectHomePage(int commandType) {
        List<CommandVo> voList = commandDao.selectAllByCommendType(commandType);
        if (CollectionUtils.isEmpty(voList)) {
            return SysResult.success(new ArrayList<>());
        }
        List<Long> groupIdList = voList.stream().map(CommandVo::getGroupId).distinct().toList();
        Map<Long, CommandGroup> groupInfoMap = commandGroupDao.selectByGroupIdList(groupIdList);
        // 顺序
        Map<Long, List<CommandVo>> map = voList.stream().collect(Collectors.groupingBy(CommandVo::getGroupId,  LinkedHashMap::new, Collectors.toList()));
        List<JSONObject> resultList = new ArrayList<>();
        for (Map.Entry<Long, List<CommandVo>> entry : map.entrySet()) {
            Long groupId = entry.getKey();
            CommandGroup commandGroup = groupInfoMap.get(groupId);
            if (null  == commandGroup){
                log.warn("分组：【{}】不存在！", groupId);
                continue;
            }
            JSONObject itemObj = new JSONObject();
            itemObj.put("name", commandGroup.getName());
            itemObj.put("rendererType", commandGroup.getRendererType());
            itemObj.put("data", entry.getValue());
            resultList.add(itemObj);
        }
        return SysResult.success(resultList);
    }

    @Override
    public SysResult<?> selectHomePageV2(String humanCode) {
        // 查询所有的分类(只取ai 首页)
        List<DigitalHumanCommandGroup> humanCommandGroupList = digitalHumanCommandGroupDao.selectCommandGroupListByHumanCode(humanCode, 2);
        if (CollectionUtils.isEmpty(humanCommandGroupList)) {
            log.warn("数字人：[{}]没有配置指令分类", humanCode);
            return SysResult.success(Collections.emptyList());
        }
        // 暂时先把附属数字人指令过滤掉
        humanCommandGroupList = humanCommandGroupList.stream().filter(item -> item.getPropertyType() != 2).toList();
        if (CollectionUtils.isEmpty(humanCommandGroupList)) {
            log.warn("数字人：[{}]过滤掉附属数字人指令，指令为空", humanCode);
            return SysResult.success(Collections.emptyList());
        }
        List<Long> groupIdList = humanCommandGroupList.stream().map(DigitalHumanCommandGroup::getGroupId).distinct().toList();
        List<CommandVo> voList = commandDao.selectByGroupIdList(groupIdList);
        Map<Long, List<CommandVo>> map = voList.stream().collect(Collectors.groupingBy(CommandVo::getGroupId, Collectors.toList()));
        List<UserCardConfigVo> resultList = new ArrayList<>();
        for (DigitalHumanCommandGroup digitalHumanCommandGroup : humanCommandGroupList) {
            Long groupId = digitalHumanCommandGroup.getGroupId();
            Integer propertyType = digitalHumanCommandGroup.getPropertyType();
            Integer sort = digitalHumanCommandGroup.getSort();
            if (propertyType != null && propertyType == 2) {
                log.warn("数字人：【{}】不支持的指令属性类型：【{}】", humanCode, propertyType);
                continue;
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
        return SysResult.success(resultList);
    }

    @Override
    public SysResult<?> selectPortalAllGroupListWithCache(Long userId) {
        String key = RedisConstants.COMMAND_GROUP_ALL_LIST;
        Set<Object> objects = redisService.zSetReverseGet(key, 0, -1);
        if (!CollectionUtils.isEmpty(objects)) {
            return SysResult.success(objects);
        }
        ArrayList<CommandGroup> resultList = new ArrayList<>();
        CommandGroup param = new CommandGroup();
        param.setCommandType(1);
        List<CommandGroup> commandGroups = commandGroupDao.selectList(param);
        if (!CollectionUtils.isEmpty(commandGroups)) {
            redisService.remove(key);
            Map<Long, CommandGroupDto> commandGroupMap = commandDao.selectAmountOfGroupId();
            if (!CollectionUtils.isEmpty(commandGroupMap)) {
                for (CommandGroup commandGroup : commandGroups) {
                    CommandGroupDto commandGroupDto = commandGroupMap.get(commandGroup.getGroupId());
                    if (null == commandGroupDto) {
                        continue;
                    }
                    Integer commandAmount = commandGroupDto.getCommandAmount();
                    if (commandAmount != null && commandAmount > 0) {
                        redisService.zSetAdd(key, commandGroup, commandGroup.getUpdateTime().getTime());
                        resultList.add(commandGroup);
                    }
                }
            }
        }
        return SysResult.success(resultList);
    }

    @Override
    public SysResult<?> listAiBrainCommandGroups(Long userId) {
        CommandGroup param = new CommandGroup();
        param.setCommandType(DigitalCommandTypeEnum.AI_BRAIN.getValue());
        List<CommandGroup> list = commandGroupDao.selectList(param);
        return SysResult.success(list);
    }

    @Override
    public SysResult<?> listAiBrainCommands(Long userId, Long groupId, String keyword) {
        if (userId == null) {
            log.warn("listAiBrainCommands fail: userId为空, groupId={}, keyword={}", groupId, keyword);
            return SysResult.fail("用户未登录");
        }
        if (groupId != null && groupId <= 0) {
            groupId = null;
        }
        if (aiBrainCustomGroupId == null) {
            log.warn("listAiBrainCommands fail: userId={}, groupId={}, keyword={}, reason=未配置command.ai-brain.custom-command-group-id",
                userId, groupId, keyword);
            return SysResult.fail("未配置自定义指令分组");
        }
        if (groupId != null) {
            CommandGroup g = commandGroupDao.selectByPrimaryKey(groupId);
            if (g == null || !Boolean.TRUE.equals(g.getStatus())
                || !Objects.equals(g.getCommandType(), DigitalCommandTypeEnum.AI_BRAIN.getValue())) {
                log.warn("listAiBrainCommands fail: userId={}, groupId={}, keyword={}, reason=指令分组无效或类型非AI大脑",
                    userId, groupId, keyword);
                return SysResult.fail("指令分组无效");
            }
        }
        String kw = StringUtils.isNotBlank(keyword) ? keyword.trim() : null;
        List<CommandVo> rows = commandDao.selectAiBrainCommandList(DigitalCommandTypeEnum.AI_BRAIN.getValue(),
            groupId, aiBrainCustomGroupId, userId, kw);
        return SysResult.success(rows);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> createAiBrainUserCommand(Long userId, String userName, CommandAiBrainRequest request) {
        if (userId == null) {
            log.warn("createAiBrainUserCommand fail: userId为空, name={}", request != null ? request.getName() : null);
            return SysResult.fail("用户未登录");
        }
        Optional<CommandGroup> customOpt = resolveAiBrainCustomGroup();
        if (customOpt.isEmpty()) {
            log.warn("createAiBrainUserCommand fail: userId={}, configuredCustomGroupId={}, reason=自定义分组不存在、已停用或command_type非AI大脑",
                userId, aiBrainCustomGroupId);
            return SysResult.fail(
                "未找到自定义指令分组或类型不匹配（请维护 command_group：groupId「" + aiBrainCustomGroupId
                    + "」且 command_type=4）");
        }
        CommandGroup group = customOpt.get();
        Long customId = group.getGroupId();
        Date now = new Date();
        Command command = new Command();
        command.setGroupId(customId);
        command.setName(request.getName().trim());
        command.setSummary(request.getSummary().trim());
        command.setCommandType(group.getCommandType());
        command.setUseNum(0L);
        command.setStatus(Boolean.TRUE);
        command.setCreateBy(userId);
        command.setCreateName(StringUtils.defaultString(userName, ""));
        command.setUpdateBy(userId);
        command.setUpdateName(StringUtils.defaultString(userName, ""));
        command.setCreateTime(now);
        command.setUpdateTime(now);
        commandDao.insertSelective(command);
        commandCache.deleteSingleGroupCache(customId);
        commandCache.deleteAllCommandCache();
        return SysResult.success();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateAiBrainUserCommand(Long userId, String userName, CommandAiBrainRequest request) {
        if (userId == null) {
            log.warn("updateAiBrainUserCommand fail: userId为空, commandId={}", request != null ? request.getId() : null);
            return SysResult.fail("用户未登录");
        }
        Optional<CommandGroup> customOpt = resolveAiBrainCustomGroup();
        if (customOpt.isEmpty()) {
            log.warn("updateAiBrainUserCommand fail: userId={}, commandId={}, configuredCustomGroupId={}, reason=自定义分组无效",
                userId, request != null ? request.getId() : null, aiBrainCustomGroupId);
            return SysResult.fail(
                "未找到自定义指令分组或类型不匹配（请维护 groupId「" + aiBrainCustomGroupId
                    + "」且 command_type=4）");
        }
        Long customId = customOpt.get().getGroupId();
        Command existing = commandDao.selectByPrimaryKey(request.getId());
        if (existing == null || !Boolean.TRUE.equals(existing.getStatus())) {
            log.warn("updateAiBrainUserCommand fail: userId={}, commandId={}, reason=指令不存在或已删除", userId, request.getId());
            return SysResult.fail("指令不存在");
        }
        if (!Objects.equals(existing.getCreateBy(), userId)) {
            log.warn("updateAiBrainUserCommand fail: userId={}, commandId={}, createBy={}, reason=无权限修改",
                userId, request.getId(), existing.getCreateBy());
            return SysResult.fail("无权限修改该指令");
        }
        if (!Objects.equals(existing.getGroupId(), customId)) {
            log.warn("updateAiBrainUserCommand fail: userId={}, commandId={}, commandGroupId={}, customGroupId={}, reason=非自定义分组指令",
                userId, request.getId(), existing.getGroupId(), customId);
            return SysResult.fail("仅支持修改自定义分组下的指令");
        }
        Command patch = new Command();
        patch.setId(request.getId());
        patch.setName(request.getName().trim());
        patch.setSummary(request.getSummary().trim());
        patch.setUpdateBy(userId);
        patch.setUpdateName(StringUtils.defaultString(userName, ""));
        patch.setUpdateTime(new Date());
        commandDao.updateByPrimaryKeySelective(patch);
        commandCache.deleteSingleGroupCache(customId);
        commandCache.deleteAllCommandCache();
        return SysResult.success();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteAiBrainUserCommand(Long userId, Long commandId) {
        if (userId == null) {
            log.warn("deleteAiBrainUserCommand fail: userId为空, commandId={}", commandId);
            return SysResult.fail("用户未登录");
        }
        if (commandId == null) {
            log.warn("deleteAiBrainUserCommand fail: userId={}, reason=commandId为空", userId);
            return SysResult.fail("指令id不能为空");
        }
        Optional<CommandGroup> customOpt = resolveAiBrainCustomGroup();
        if (customOpt.isEmpty()) {
            log.warn("deleteAiBrainUserCommand fail: userId={}, commandId={}, configuredCustomGroupId={}, reason=自定义分组无效",
                userId, commandId, aiBrainCustomGroupId);
            return SysResult.fail(
                "未找到自定义指令分组或类型不匹配（请维护 groupId「" + aiBrainCustomGroupId
                    + "」且 command_type=4）");
        }
        Long customId = customOpt.get().getGroupId();
        Command existing = commandDao.selectByPrimaryKey(commandId);
        if (existing == null || !Boolean.TRUE.equals(existing.getStatus())) {
            log.warn("deleteAiBrainUserCommand fail: userId={}, commandId={}, reason=指令不存在或已删除", userId, commandId);
            return SysResult.fail("指令不存在");
        }
        if (!Objects.equals(existing.getCreateBy(), userId)) {
            log.warn("deleteAiBrainUserCommand fail: userId={}, commandId={}, createBy={}, reason=无权限删除",
                userId, commandId, existing.getCreateBy());
            return SysResult.fail("无权限删除该指令");
        }
        if (!Objects.equals(existing.getGroupId(), customId)) {
            log.warn("deleteAiBrainUserCommand fail: userId={}, commandId={}, commandGroupId={}, customGroupId={}, reason=非自定义分组指令",
                userId, commandId, existing.getGroupId(), customId);
            return SysResult.fail("仅支持删除自定义分组下的指令");
        }
        commandDao.invalid(commandId);
        commandCache.deleteSingleGroupCache(customId);
        commandCache.deleteAllCommandCache();
        return SysResult.success("删除成功！");
    }

    /**
     * 解析 AI 大脑「自定义」分组：固定名称 + command_type=4，得到精确 group_id 供列表 SQL 与写操作使用。
     */
    private Optional<CommandGroup> resolveAiBrainCustomGroup() {
        CommandGroup group = commandGroupDao.selectByPrimaryKey(aiBrainCustomGroupId);
        if (group == null || !Boolean.TRUE.equals(group.getStatus())) {
            log.warn("未找到自定义指令分组 groupId={}", aiBrainCustomGroupId);
            return Optional.empty();
        }
        if (!Objects.equals(group.getCommandType(), DigitalCommandTypeEnum.AI_BRAIN.getValue())) {
            log.warn("自定义指令分组 command_type 非 AI大脑 groupId={} type={}", group.getGroupId(), group.getCommandType());
            return Optional.empty();
        }
        return Optional.of(group);
    }
}
