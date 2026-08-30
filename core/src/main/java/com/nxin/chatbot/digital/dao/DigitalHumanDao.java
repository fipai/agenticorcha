package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.vo.HumanUniSphereExternalRow;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface DigitalHumanDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalHuman record);

    int insertSelective(DigitalHuman record);

    DigitalHuman selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalHuman record);

    int updateByPrimaryKey(DigitalHuman record);

    int getDigitalHumanListCountTotal(DigitalHuman digitalHuman);

    List<DigitalHuman> getDigitalHumanList(DigitalHuman digitalHuman);

    /**
     * 管理端列表：按数字人 id 批量查询当前有效的 UniSphere 外部主键（{@code binding_type=2} 每人一行；SQL 用
     * ROW_NUMBER 防御历史重复）。
     *
     * @param humanIds 数字人主键列表；空列表时不应调用（调用方保证）
     */
    List<HumanUniSphereExternalRow> selectManageListUniSphereExternalIdByHumanIds(@Param("humanIds") List<Long> humanIds);

    int getDigitalHumanListBySystemIdCountTotal(DigitalHuman digitalHuman);

    List<DigitalHuman> getDigitalHumanListBySystemId(DigitalHuman digitalHuman);

    /**
     * 逻辑删除
     *
     * @param ids      数字人id
     * @param boId     用户id
     * @param userName 用户名
     * @return 修改数量
     */
    int deleteByIds(@Param("ids") List<Long> ids, @Param("boId") Long boId, @Param("userName") String userName);

    /**
     * 通过公众号id获取已绑定的数字人
     *
     * @param accountId 公众号id
     * @return 数字人列表
     */
    int getDigitalHumanCountByAccountId(@Param("accountId") Long accountId, @Param("id") Long id);

    int getPortalDigitalHumanListCountTotal(DigitalHuman digitalHuman);

    List<DigitalHuman> getPortalDigitalHumanList(DigitalHuman digitalHuman);

    /**
     * 数字人列表（不分页）
     *
     * @param digitalHuman digitalHuman
     * @return list
     */
    List<DigitalHuman> getPortalDigitalHumanListNoPage(DigitalHuman digitalHuman);

    /**
     * 会话核心获取数字人信息
     *
     * @param accountId 公众号id
     * @return 数字人
     */
    DigitalHuman getDigitalHumanByAccountId(Long accountId);


    /**
     * 基本查询（排除形象相关）
     * @param id
     * @return
     */
    DigitalHuman selectExcludeAppearance(Long id);

    /**
     * 会话核心获取数字人信息
     *
     * @param code code
     * @return 数字人
     */
    DigitalHuman getDigitalHumanByCode(String code);

    DigitalHuman selectByCode(@Param("code") String code);

    List<DigitalHuman> selectListBySpecificationId(Long specificationId);

    /**
     * 所有类型
     *
     * @param userId userId
     * @return list
     */
    List<String> selectAllBusinessType(Long userId);


    /**
     * 类型
     *
     * @param humanCode userId
     * @return list
     */
    List<String> selectAffiliateBusinessType(@Param("humanCode")String humanCode);

    /**
     * 所有code
     *
     * @return list
     */
    List<String> selectAllCodeList();


    /**
     * 公众号信息和数字人code
     *
     * @return List
     */
    List<DigitalHuman> selectAccountAndHumanCode();

    /**
     * 批量查询数字人信息
     * @param list
     * @return
     */
    @MapKey("id")
    Map<Long, DigitalHuman> batchSelectHumanInfo(@Param("list") List<Long> list);


    int getDigitalHumanAffiliateListByHumanCodeCountTotal(DigitalHuman digitalHuman);
    /**
     * 根据code获取附属数字人列表
     *
     * @param digitalHuman digitalHuman
     * @return list
     */
    List<DigitalHuman> getDigitalHumanAffiliateListByHumanCode(DigitalHuman digitalHuman);

    /**
     * 根据主数字人 code 查附属数字人全量列表（无 limit；WHERE 与 {@link #getDigitalHumanAffiliateListByHumanCode} 一致）。
     */
    List<DigitalHuman> getDigitalHumanAffiliateListByHumanCodeAll(DigitalHuman digitalHuman);

    List<DigitalHuman> getDigitalHumanAll(DigitalHuman digitalHuman);

    /**
     * 获取数字人头像信息
     * @return 返回数字人头像信息
     */
    List<DigitalHuman> getDigitalHumanFigureAll();


    /**
     * 通过指令id获取数字人
     * @param commandGroup
     * @return
     */
    List<DigitalHuman> getDigitalHumanByCommandGroup(@Param("commandGroup") Long commandGroup);


    /**
     * 查询功能绑定数字人
     * @param functionCode 功能code
     * @return
     */
    List<DigitalHuman> selectFunctionBindingHumanInfo(@Param("functionCode") String functionCode);


     /**
     * 查询技能绑定数字人
     * @param skillId 技能id
     * @return
     */
    List<DigitalHuman> selectSkillBindingHumanInfo(@Param("skillId") Long skillId);

    /**
     * 按公众号 account_id 查询有效数字人列表（status=1 且未冻结，account_id 非 0）。
     */
    List<DigitalHuman> selectListByAccountId(@Param("accountId") Long accountId);

}