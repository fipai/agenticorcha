package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.dto.FunctionDetailRecord;
import com.nxin.chatbot.digital.vo.FunctionIdBriefInfoVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.vo.FunctionStandardSkillDescRowVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface FunctionDetailDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionDetail record);

    int insertSelective(FunctionDetail record);

    FunctionDetail selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionDetail record);

    int updateByPrimaryKey(FunctionDetail record);

    /**
     * 查询最大排序
     * @return
     */
    Integer selectMaxOrder();

    /**
     * 查询总数
     *
     * @param functionDetailParam
     * @return
     */
    int selectTotalAmount(FunctionDetailParam functionDetailParam);

    /**
     * 查询总数
     *
     * @param functionDetailParam
     * @return
     */
    int selectTotalAmountByCategory(FunctionDetailParam functionDetailParam);


    /**
     * 分页查询
     *
     * @param functionDetailParam
     * @return
     */
    List<FunctionDetail> selectPageList(FunctionDetailParam functionDetailParam);


    /**
     * 分页查询
     *
     * @param functionDetailParam
     * @return
     */
    List<FunctionDetail> selectPageListByCategory(FunctionDetailParam functionDetailParam);


    /**
     * 置为无效
     * @param code
     * @return
     */
    int updateStateByCode(@Param("code") String code, @Param("state") int state);


    /**
     * 按主键更新 state。
     */
    int updateStateById(@Param("id") Long id, @Param("state") int state);

    /**
     * 按主键更新 create_state。
     */
    int updateCreateStateById(@Param("id") Long id, @Param("createState") int createState);

    int deleteByCode(@Param("code") String code);

    /**
     * 通过list查询
     * @param list
     * @return
     */
    List<FunctionDetail> selectBatchOfId(@Param("list") List<Long> list);


    FunctionDetail selectByCode(@Param("code") String code);


    FunctionDetail selectByName(@Param("name") String name);

    FunctionDetail selectByEnglishNameAndOwner(@Param("englishName") String englishName,
        @Param("ownerType") Integer ownerType,
        @Param("ownerId") String ownerId,
        @Param("excludeId") Long excludeId);

    FunctionDetail selectByNameAndOwner(@Param("name") String name,
        @Param("ownerType") Integer ownerType,
        @Param("ownerId") String ownerId,
        @Param("excludeId") Long excludeId,
        @Param("datasetFetchMode") Integer datasetFetchMode);


    /**
     * 查询技能详情
     * @param list
     * @return
     */
    List<FunctionDetailVo> selectVoListByIdList(@Param("list") List<Long> list);

    /**
     * 查询技能详情总数(仅查询技能广场)
     * @param categoryCodeList
     * @return
     */
    int  selectSquareVoCount(@Param("categoryCodeList") List<String> categoryCodeList);

    /**
     * 查询技能详情分页列表(仅查询技能广场)
     * @param startIndex
     * @param pageSize
     * @param categoryCodeList
     * @return
     */
    List<FunctionDetailVo> selectSquareVoPageList(@Param("startIndex") int startIndex, @Param("pageSize") int pageSize, @Param("categoryCodeList") List<String> categoryCodeList);


    /**
     * 查询功能详情
     * @param functionId
     * @return
     */
    FunctionDetailVo selectVoDetail(@Param("functionId") Long functionId);

    /**
     * 查询技能明细
     * @param skillId
     * @return
     */
    FunctionDetailVo selectSkillDetail(@Param("skillId") Long skillId);


    /**
     * 查询技能详情分页列表(通过分类和首页分类)
     *
     * @param record 分页与分类条件
     * @return 列表
     */
    List<FunctionDetailVo> selectVoPageListByCategoryAndHomepage(FunctionDetailRecord record);

    /**
     * 查询技能详情总数(条件与 {@link #selectVoPageListByCategoryAndHomepage} 一致)
     *
     * @param record 分类与筛选条件（分页字段不参与计数）
     * @return 去重后的功能条数
     */
    int selectVoCountByCategoryAndHomepage(FunctionDetailRecord record);

    /**
     * 门户推荐技能：全表范围内 {@code function_property.is_recommended=1}，按 {@code recommend_update_time} 倒序。
     *
     * @param stateList                      {@code function_detail.state} 过滤，与分类列表接口发布态约定一致时传 {@code List.of(1)}
     * @param limit                          最大条数上限（防止一次拉取过大）
     * @param ownerType                      数据归属类型；技能商店推荐列表传 {@code 1}（系统级）
     * @param requirePermissionCenterBinding 为 {@code true} 时要求存在 binding_type=2 的有效权限中心绑定
     */
    List<FunctionDetailVo> selectRecommendedSkillBriefsList(@Param("stateList") List<Integer> stateList,
        @Param("limit") int limit,
        @Param("ownerType") Integer ownerType,
        @Param("requirePermissionCenterBinding") Boolean requirePermissionCenterBinding);

    /**
     * 门户推荐技能总数（条件与 {@link #selectRecommendedSkillBriefsList} 一致，不含 LIMIT）。
     */
    int countRecommendedSkillBriefs(@Param("stateList") List<Integer> stateList,
        @Param("ownerType") Integer ownerType,
        @Param("requirePermissionCenterBinding") Boolean requirePermissionCenterBinding);

    /**
     * 门户推荐技能分页列表（条件与 {@link #selectRecommendedSkillBriefsList} 一致）。
     */
    List<FunctionDetailVo> selectRecommendedSkillBriefsPage(@Param("stateList") List<Integer> stateList,
        @Param("ownerType") Integer ownerType,
        @Param("requirePermissionCenterBinding") Boolean requirePermissionCenterBinding,
        @Param("offset") int offset,
        @Param("limit") int limit);

    /**
     * 查询当前用户自己创建的功能/技能（ownerType=2 用户级），按更新时间倒序。
     *
     * @param ownerType      归属类型，2=用户级
     * @param ownerId        归属主体ID（用户boId）
     * @param stateList      功能状态过滤
     * @param isFarmFunction 非场视角时排除场级功能
     */
    List<FunctionSimpleDetailVo> selectMyCreatedFunctions(@Param("ownerType") Integer ownerType,
                                                    @Param("ownerId") String ownerId,
                                                    @Param("stateList") List<Integer> stateList,
                                                    @Param("isFarmFunction") Boolean isFarmFunction);

    /**
     * 门户「我的技能」按归属类型查询。
     * 用户级（ownerType=2）按 {@code ownerId} 过滤；系统级（ownerType=1）须传 {@code createBoId} 限定创建人。
     *
     * @param ownerType      归属类型：1=系统级、2=用户级
     * @param ownerId        归属主体 ID；用户级传当前用户 boId；系统级可 null
     * @param createBoId     创建人 boId；系统级 ownerType=1 时传当前用户；用户级可 null
     * @param stateList      功能状态白名单；与 {@code excludeDeletedState} 可同时使用
     * @param excludeDeletedState 非 null 时排除该 state（如已删除 {@code -1}）
     * @param isFarmFunction 非场视角时排除场级功能
     * @param versionType      非 null 时限定 {@code function_detail.version_type}（如标准版 {@code 2}）
     */
    List<FunctionSimpleDetailVo> selectFunctionsByOwnerTypeForPortal(@Param("ownerType") Integer ownerType,
        @Param("ownerId") String ownerId,
        @Param("createBoId") Long createBoId,
        @Param("stateList") List<Integer> stateList,
        @Param("excludeDeletedState") Integer excludeDeletedState,
        @Param("isFarmFunction") Boolean isFarmFunction,
        @Param("versionType") Integer versionType);

    /**
     * 按技能分类编码查询 function 精简字段（id/code/name），条件与分类列表一致：fc.status=1、可选 state；
     * {@code isFarmFunction} 为门户视角：{@code false} 时 SQL 排除场级功能；{@code true} 不按场级过滤（全量）。
     *
     * @param limit 上限（如 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_LIST_BY_CATEGORY_CODE_MAX_ROWS}）
     */
    List<FunctionIdBriefInfoVo> selectIdCodeNameByCategoryCode(@Param("categoryCode") String categoryCode,
                                                               @Param("stateList") List<Integer> stateList,
                                                               @Param("isFarmFunction") Boolean isFarmFunction,
                                                               @Param("limit") int limit);

    /**
     * 按 function_id 批量查 english_name / owner_type / version_type / skill_md_description（轻量，不走 skill meta）。
     */
    List<FunctionStandardSkillDescRowVo> selectStandardSkillDescRowsByFunctionIds(
        @Param("functionIds") List<Long> functionIds);

}
