package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.HomepageFunctionBinding;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 首页功能分类扩展绑定
 */
@Repository
public interface HomepageFunctionBindingDao {

    /**
     * 删除某首页功能分类下全部绑定（所有 bind_type）
     *
     * @param homepageFunctionId 首页功能分类id
     * @return 删除行数
     */
    int deleteByHomepageFunctionId(@Param("homepageFunctionId") Long homepageFunctionId);

    /**
     * 删除某首页功能分类下指定类型的绑定
     *
     * @param homepageFunctionId 首页功能分类id
     * @param bindType           绑定类型
     * @return 删除行数
     */
    int deleteByHomepageFunctionIdAndBindType(@Param("homepageFunctionId") Long homepageFunctionId,
            @Param("bindType") Integer bindType);

    /**
     * 批量插入
     *
     * @param list 列表
     * @return 插入行数
     */
    int insertBatch(@Param("list") List<HomepageFunctionBinding> list);

    /**
     * 查询指定类型的绑定值列表（按 sort、id 排序）
     *
     * @param homepageFunctionId 首页功能分类id
     * @param bindType           绑定类型
     * @return bind_value 列表
     */
    List<String> selectBindValuesByHomepageFunctionIdAndBindType(
            @Param("homepageFunctionId") Long homepageFunctionId,
            @Param("bindType") Integer bindType);

    /**
     * 按绑定类型查询全库去重后的 bind_value
     *
     * @param bindType 绑定类型
     * @return 去重后的编码列表
     */
    List<String> selectDistinctBindValuesByBindType(@Param("bindType") Integer bindType);
}
