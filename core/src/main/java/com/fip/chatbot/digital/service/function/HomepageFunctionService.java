package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.HomepageFunctionParam;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.common.entity.SysResult;

import java.util.List;
import java.util.Map;

/**
 * 首页功能管理
 */
public interface HomepageFunctionService {

    /**
     * 分页查询列表
     */
    SysResult<?> getManageHomepageFunctionPageList(HomepageFunctionParam param);

    /**
     * 新增
     */
    SysResult<?> insertHomepageFunction(HomepageFunctionParam param, Long boId);

    /**
     * 更新
     */
    SysResult<?> updateHomepageFunction(HomepageFunctionParam param, Long boId);

    /**
     * 详情
     */
    SysResult<?> detail(Long id);

    /**
     * 删除
     */
    SysResult<?> deleteByCode(String code, Long boId);


    /**
     * 查询首页功能列表通过功能ID列表查询
     */
    List<HomepageFunctionDetailVo> getFunctionHomepageFunctionList(List<Long> functionIdList);


    /**
     * 功能主键 id → 绑定的首页分类一行；同一功能多条关联时按首页 {@code order} 升序、{@code update_time} 倒序取一条。
     */
    Map<Long, HomepageFunctionDetailVo> getFunctionHomepageFunctionMap(List<Long> functionIdList);

    /**
     * 查询首页功能列表通过分类列表查询
     * @param categoryList 分类列表
     * @return 首页功能列表
     */
    List<HomepageFunctionDetailVo> selectHomepageCategoryListByType(List<String> categoryList);
}
