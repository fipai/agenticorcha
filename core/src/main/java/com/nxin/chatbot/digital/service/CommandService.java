package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.vo.CommandAiBrainRequest;
import com.nxin.chatbot.digital.vo.CommandParam;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import com.nxin.common.entity.SysResult;

public interface CommandService {
    /**
     * 新增指令分类
     *
     * @param commandGroup
     * @return
     */
    SysResult<?> addGroup(Long userId, CommandGroup commandGroup);


    /**
     * 更新指令分类
     *
     * @param commandGroup
     * @return
     */
    SysResult<?> updateGroup(Long userId, CommandGroup commandGroup);


    /**
     * 删除指令分类
     *
     * @param groupId
     * @return
     */
    SysResult<?> deleteGroup(Long userId, Long groupId);


    /**
     * 查询指令分类列表
     * 不走缓存（缓存中排除了指令为空的分类）
     *
     * @param commandGroup
     * @return
     */
    SysResult<?> selectGroupList(Long userId, CommandGroup commandGroup);


    /**
     * 新增指令
     *
     * @param command
     * @return
     */
    SysResult<?> add(Long userId, String userName, Command command);


    /**
     * 更新指令
     *
     * @param command
     * @return
     */
    SysResult<?> update(Long userId, String userName, Command command);


    /**
     * 删除指令
     *
     * @param commandId
     * @return
     */
    SysResult<?> delete(Long userId, Long commandId);


    /**
     * 查询指令分页列表
     *
     * @param manageCommandParam
     * @return
     */
    SysResult<?> selectPageList(Long userId, ManageCommandParam manageCommandParam);


    /**
     * 查询json list
     *
     * @param userId
     * @return
     */
    SysResult<?> selectCommandGroupJsonList(Long userId, Integer commandType);


    /**
     * 查询匹配指令
     *
     * @param userId
     * @param command
     * @return
     */
    SysResult<?> selectCommonCommandMatchList(Long userId, Command command);


    /**
     * 查询指令（groupId存在 通过groupId）
     *
     * @param userId
     * @param groupId
     * @return
     */
    SysResult<?> selectListByGroupId(Long userId, Long groupId);


    /**
     * 查询所有的命令分类
     * @param userId
     * @return
     */
    SysResult<?> selectPortalAllGroupListWithCache(Long userId);

    /**
     * 查询指令通过分类列表字符串
     *
     * @param userId       用户 id
     * @param commandParam 查询参数
     * @return 列表
     */
    SysResult<?> selectListByGroupIdsStr(Long userId, CommandParam commandParam);


    /**
     * 查询数字人指令列表
     * @param commandParam
     * @return
     */
    SysResult<?> selectHumanCommendList(CommandParam commandParam);






    /**
     * 更新指令使用次数
     * @param userId
     * @param commandId
     * @return
     */
    SysResult<?> updateUseNum(Long userId, Long commandId);


    /**
     * 通过业务类型查询首页
     * @param commandType
     * @return
     */
    SysResult<?> selectHomePage(int commandType);

    /**
     * 数字人首页
     * @param humanCode
     * @return
     */
    SysResult<?> selectHomePageV2(String humanCode);

    /**
     * AI 大脑：查询 command_type=4 下的指令分组（Tab；含「自定义」等，前端用返回的 group_id 调列表接口）。
     *
     * @param userId 当前用户
     * @return 分组列表
     */
    SysResult<?> listAiBrainCommandGroups(Long userId);

    /**
     * AI 大脑：指令列表（自定义分组仅本人）。
     *
     * @param userId  当前用户
     * @param groupId 可选，null 表示全部分组
     * @param keyword 可选模糊
     * @return 列表
     */
    SysResult<?> listAiBrainCommands(Long userId, Long groupId, String keyword);

    /**
     * AI 大脑：创建用户自定义指令（写入「自定义」分组，与分组列表中的该 Tab id 一致）。
     */
    SysResult<?> createAiBrainUserCommand(Long userId, String userName, CommandAiBrainRequest request);

    /**
     * AI 大脑：更新本人自定义指令。
     */
    SysResult<?> updateAiBrainUserCommand(Long userId, String userName, CommandAiBrainRequest request);

    /**
     * AI 大脑：删除本人自定义指令。
     */
    SysResult<?> deleteAiBrainUserCommand(Long userId, Long commandId);

}

