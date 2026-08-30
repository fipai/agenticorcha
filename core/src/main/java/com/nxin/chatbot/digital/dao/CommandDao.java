package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.business.domain.param.ObjectCommandParam;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.dto.CommandGroupDto;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface CommandDao {
    int deleteByPrimaryKey(Long id);

    int insert(Command record);

    int insertSelective(Command record);

    Command selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(Command record);

    int updateByPrimaryKey(Command record);

    /**
     * 删除
     * @param id
     * @return
     */
    int invalid(@Param("id") Long id);


    /**
     * 查询数量
     * @param manageCommandParam
     * @return
     */
    int selectAmount(ManageCommandParam manageCommandParam);


    /**
     * 分页查询
     * @param manageCommandParam
     * @return
     */
    List<CommandVo> selectPageList(ManageCommandParam manageCommandParam);


    /**
     * 查询关联指令集合(只查常用指令)
     * @param command
     * @return
     */
    List<Command> selectCommonCommandMatchList(Command command);

    /**
     * 通过groupId查询管理指令数量
     * @param groupId
     * @return
     */
    int selectAmountByGroupId(@Param("groupId") Long groupId);

    /**
     * 插叙的
     * @return
     */
    @MapKey("groupId")
    Map<Long, CommandGroupDto> selectAmountOfGroupId();


    /**
     * 批量查询关联指令集合
     * @return
     */
    List<Command> batchSelectMatchList(@Param("list")String[] list);


    /**
     * 更新指令使用次数
     * @param commandId
     * @param useNum
     * @return
     */
    int updateUseNum(@Param("commandId") Long commandId, @Param("useNum") long useNum);

    /**
     * 数字人指令列表
     * @param humanId
     * @return
     */
    List<Command> selectHumanCommandList(@Param("humanId") Long humanId);



    /**
     * 通过commendType查询
     * @param commendType
     * @return
     */
    List<CommandVo> selectAllByCommendType(@Param("commandType") Integer commendType);

    /**
     * 通过groupIdList查询
     * @param groupIdList
     * @return
     */
    List<CommandVo> selectByGroupIdList(@Param("list") List<Long> groupIdList);



    List<CommandVo> selectObjectCommandPageList(ObjectCommandParam param);



    Integer selectObjectCommandCount(ObjectCommandParam param);

    /**
     * AI 大脑（command_type）常用指令列表。
     * <p>{@code customGroupId} 为「自定义」分组的精确主键（由 Service 从配置或库解析后传入）；{@code groupId} 为用户当前选中的 Tab 对应分组，可为 null 表示全部。</p>
     *
     * @param commandType   固定为 AI 大脑枚举值 4
     * @param groupId       可选；null 表示全部分组
     * @param customGroupId 「自定义」分组 group_id，不可为 null（由 Service 保证）
     * @param userId        当前用户，用于自定义分组仅本人
     * @param keyword       可选模糊
     */
    List<CommandVo> selectAiBrainCommandList(@Param("commandType") Integer commandType,
        @Param("groupId") Long groupId,
        @Param("customGroupId") Long customGroupId,
        @Param("userId") Long userId,
        @Param("keyword") String keyword);

}