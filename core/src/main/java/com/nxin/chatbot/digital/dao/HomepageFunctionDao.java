package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.HomepageFunction;
import com.nxin.chatbot.digital.domain.param.HomepageFunctionParam;
import java.util.List;

import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface HomepageFunctionDao {
    int deleteByPrimaryKey(Long id);

    int insert(HomepageFunction record);

    int insertSelective(HomepageFunction record);

    HomepageFunction selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(HomepageFunction record);

    int updateByPrimaryKey(HomepageFunction record);

    HomepageFunction selectByCode(@Param("code") String code);

    HomepageFunction selectByName(@Param("name") String name);

    /**
     * 按名称与分类类型查询（同一分类类型下名称唯一校验用）
     *
     * @param name               名称
     * @param classificationType 分类类型
     * @return 记录或 null
     */
    HomepageFunction selectByNameAndClassificationType(@Param("name") String name,
            @Param("classificationType") Integer classificationType);

    int deleteByCode(@Param("code") String code);

    int selectTotalAmount(HomepageFunctionParam param);

    List<HomepageFunction> selectPageList(HomepageFunctionParam param);

    Integer selectMaxOrder();


    /**
     * 根据功能id查询爱思首页功能详情
     * @param functionIdList
     * @return
     */
    List<HomepageFunctionDetailVo> selectFunctionHomepageFunction(@Param("functionIdList") List<Long> functionIdList);

     /**
     * 查询功能广场首页业务分类列表
     * @return
     */
    List<HomepageFunction> selectSquareTypeList();
}