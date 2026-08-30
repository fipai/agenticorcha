package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.config.ArchitecturePrivilegesConfigAccessor;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBindingParam;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionExternalBindingService;
import com.nxin.chatbot.digital.vo.ExternalDatasetMockOptionVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 功能外部资源绑定（如数据集等），路径与 {@link FunctionSkillManageController} 并列。
 */
@RestController
@RequestMapping("/api/manage/v1/digital/function/")
@Slf4j
@Validated
public class FunctionExternalBindingManageController extends BaseController {

    @Resource
    private FunctionExternalBindingService functionExternalBindingService;

    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;

    @Resource
    private ArchitecturePrivilegesConfigAccessor architecturePrivilegesConfigAccessor;

    @PutMapping("external-binding")
    public SysResult<?> replace(@RequestBody FunctionExternalBindingParam param) {
        Long userId = getLoginUserBoId();
        log.info("覆盖功能外部绑定, param:{}, userId:{}", param, userId);
        return functionExternalBindingService.replaceBindings(param, userId);
    }

    @PostMapping("external-binding")
    public SysResult<?> add(@RequestBody FunctionExternalBinding binding) {
        Long userId = getLoginUserBoId();
        log.info("新增功能外部绑定, binding:{}, userId:{}", binding, userId);
        return functionExternalBindingService.addBinding(binding, userId);
    }

    @DeleteMapping("external-binding")
    public SysResult<?> deleteById(@RequestBody FunctionExternalBinding param) {
        Long userId = getLoginUserBoId();
        log.info("删除功能外部绑定, id:{}, userId:{}", param.getId(), userId);
        return functionExternalBindingService.deleteById(param.getId(), userId);
    }

    @PostMapping("external-binding/list")
    public SysResult<?> list(HttpServletRequest request, @RequestBody FunctionExternalBindingParam param) {
        Long functionId = param.getFunctionId();
        log.info("查询功能外部绑定列表, functionId:{}, bindingType:{}", functionId, param.getBindingType());
        return SysResult.success(functionExternalBindingService.listActive(functionId, param.getBindingType()));
    }

    /**
     * MOCK：可选数据集下拉数据，供管理端「MOCK 选择」模式使用（见前端 USE_MOCK_DATASET_SELECTOR）。
     * 当前默认以手工录入 external_id 为主；保留本接口便于对接真实数据集目录或快速切回 MOCK 交互。
     */
    @PostMapping("external-binding/dataset-options-mock")
    public SysResult<?> datasetOptionsMock() {
        log.info("MOCK external-binding/dataset-options-mock");
        List<ExternalDatasetMockOptionVo> list = List.of(
                new ExternalDatasetMockOptionVo("mock-dataset-001", "示例数据集 A", "MOCK：生猪养殖主题问答样本库"),
                new ExternalDatasetMockOptionVo("mock-dataset-002", "示例数据集 B", "MOCK：行情与报表摘要库"),
                new ExternalDatasetMockOptionVo("mock-dataset-003", "示例数据集 C", "MOCK：空描述占位")
        );
        return SysResult.success(list);
    }

    /**
     * 管理端数据集绑定：当前登录用户在架构权限中的「数据集」子树（与门户
     * {@link com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService#treeUserDataset} 同源）。
     * <p>集团 id 取自 Apollo {@code ai.brain.architecture.privileges.config} → {@code skillConfig.defaultGroupId}，
     * 前端无需传参。仅 {@code node_type=privilege} 的节点可作为绑定目标：external_id 对应 {@code privilege_code}，
     * 名称对应 {@code full_name}。</p>
     */
    @PostMapping("external-binding/dataset-privilege-tree")
    public SysResult<?> datasetPrivilegeTree() {
        Long userId = getLoginUserBoId();
        if (userId == null) {
            return SysResult.fail("用户未登录");
        }
        com.alibaba.fastjson2.JSONObject skillConfig = architecturePrivilegesConfigAccessor.getSkillConfigOrNull();
        if (skillConfig == null) {
            return SysResult.fail(ArchitecturePrivilegesConfigAccessor.skillConfigMissingUserHint());
        }
        String defaultGroupIdStr =
            architecturePrivilegesConfigAccessor.readSkillConfigTrimmedString(skillConfig, "defaultGroupId");
        if (StringUtils.isBlank(defaultGroupIdStr)) {
            return SysResult.fail("请在 Apollo 配置项 " + ArchitecturePrivilegesConfigAccessor.APOLLO_PRIVILEGES_CONFIG_KEY
                + " 的 skillConfig 中填写 defaultGroupId（集团 id）");
        }
        final long groupId;
        try {
            groupId = Long.parseLong(defaultGroupIdStr.trim());
        } catch (NumberFormatException e) {
            log.warn("datasetPrivilegeTree() defaultGroupId 非法: {}", defaultGroupIdStr);
            return SysResult.fail("skillConfig.defaultGroupId 不是有效的数字");
        }
        try {
            List<JSONObject> tree = architecturePrivilegesService.treeUserDataset(userId, groupId);
            return SysResult.success(tree);
        } catch (IllegalArgumentException e) {
            log.warn("datasetPrivilegeTree() 拉取权限树失败: {}", e.getMessage());
            return SysResult.fail(StringUtils.defaultIfBlank(e.getMessage(), "加载数据集权限树失败"));
        } catch (RuntimeException e) {
            log.error("datasetPrivilegeTree() 异常, userId={}", userId, e);
            return SysResult.fail("加载数据集权限树失败");
        }
    }
}
