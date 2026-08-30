package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBindingParam;
import com.nxin.chatbot.digital.vo.FunctionExternalBindingActiveVo;
import com.nxin.common.entity.SysResult;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface FunctionExternalBindingService {

    /**
     * 按功能 + 类型整体覆盖：先将该类型下有效记录逻辑删，再批量插入新顺序。
     */
    SysResult<?> replaceBindings(FunctionExternalBindingParam param, Long userId);

    SysResult<?> addBinding(FunctionExternalBinding binding, Long userId);

    /** 按主键物理删除一行。 */
    SysResult<?> deleteById(Long id, Long userId);

    /**
     * @param bindingType 为空则返回该功能下全部类型的有效绑定
     */
    List<FunctionExternalBinding> listActive(Long functionId, Byte bindingType);

    /**
     * 批量判断哪些功能存在指定类型的有效绑定（至少一行即视为存在）。
     */
    Set<Long> findFunctionIdsWithActiveBinding(Collection<Long> functionIds, byte bindingType);

    /**
     * 单功能：优先读 Redis 中「活跃 DATASET 绑定」快照，未命中则查库并写入短 TTL（含空列表，避免穿透）。
     */
    List<FunctionExternalBinding> loadDatasetBindingsFromCacheOrDb(Long functionId);

    /**
     * 多功能：MGET 绑定列表缓存；未命中的 id 合并一次 DB 后按 function 回写；返回 key 顺序与入参一致（{@link java.util.LinkedHashMap}）。
     *
     * 用来查询绑定的数据集列表
     */
    Map<Long, List<FunctionExternalBinding>> loadDatasetBindingsByFunctionIdsFromCacheOrDb(
            List<Long> orderedFunctionIds);

    /**
     * 按外部 id 批量解析有效绑定：优先 Redis 单 externalId 短缓存（值为 {@link FunctionExternalBindingActiveVo} JSON），
     * 未命中则联查 {@code function_detail} 合并查库并回写；返回 Map 的 key 为 {@code function_id}，
     * 与 {@link com.nxin.chatbot.digital.dao.FunctionExternalBindingDao#selectActiveMapByExternal} 合并} 合并规则一致。
     *
     * 用来查询技能是否注册到了权限中心（bindType 为 2）
     *
     * @param externalIds 外部主键集合，null 或空时返回空 Map
     */
    Map<Long, FunctionExternalBindingActiveVo> loadActiveMapByExternalIdsFromCacheOrDb(Collection<String> externalIds,
        byte bindingType);

    /** 绑定写库后删除对应「externalId + bindingType」缓存条目，避免读到旧映射。 */
    void evictActiveBindingCacheForExternalId(byte bindingType, String externalId);

    /**
     * 功能主档更新后，失效其下全部有效外部绑定的按 externalId 反查缓存（VO 联查含 {@code is_farm_function}、icon 等）。
     */
    void evictActiveBindingCacheForFunctionId(Long functionId);
}
