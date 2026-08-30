package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanI18n;
import com.nxin.chatbot.digital.domain.param.HumanAppearanceParam;
import com.nxin.chatbot.digital.domain.voice.VoiceConfig;
import com.nxin.chatbot.digital.domain.param.DigitalHumanChannelSaveParam;
import com.nxin.chatbot.digital.enums.DigitalHumanChannelFeatureEnum;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.service.DigitalHumanI18nService;
import com.nxin.chatbot.digital.service.VoiceService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 管理: 数字人接口
 *
 * @author slj
 * @date 2023/08/08 16:32
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/")
public class DigitalHumanManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanManageController.class);

    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private VoiceService voiceService;
    @Resource
    private DigitalHumanI18nService digitalHumanI18nService;
    @Resource
    private DigitalHumanChannelService digitalHumanChannelService;

    /**
     * 1、管理：列表查询接口
     * @param request request
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @PostMapping("human/list")
    public SysResult<?> getDigitalHumanList(HttpServletRequest request, @RequestBody DigitalHuman digitalHuman) {
        Long boId = getLoginUserBoId(request);
        digitalHuman.getParams().put("userId",boId);
        return digitalHumanService.getManageDigitalHumanList(digitalHuman);
    }

    /**
     * 2、管理：新增接口
     * @param digitalHuman 数字人参数
     * @return 数字人
     */
    @PostMapping("human/add")
    public SysResult<?> addDigitalHuman(@RequestBody @Valid DigitalHuman digitalHuman) {
        UserVo userVo = getCasLoginUser();
        digitalHuman.getParams().put("userId",userVo.getBoId());
        digitalHuman.getParams().put("userName",userVo.getShowName());
        try {
            return digitalHumanService.addDigitalHuman(digitalHuman);
        } catch (RuntimeException e) {
            logger.error("新增数字人异常：{}", e.getMessage());
            return SysResult.fail("新增数字人异常");
        }
    }

    /**
     * 3、管理：编辑接口
     * @param digitalHuman 数字人参数
     * @return 数字人
     */
    @PutMapping("human/update")
    public SysResult<?> updateDigitalHuman(@RequestBody DigitalHuman digitalHuman) {
        UserVo userVo = getCasLoginUser();
        digitalHuman.getParams().put("userId",userVo.getBoId());
        digitalHuman.getParams().put("userName",userVo.getShowName());
        try {
            return digitalHumanService.updateDigitalHuman(digitalHuman);
        } catch (RuntimeException e) {
            logger.error("编辑数字人异常", e);
            return SysResult.fail("编辑数字人异常");
        }
    }

    /**
     * 4、管理：删除接口
     * @param request request
     * @param ids 数字人id 列表
     * @return 数字人
     */
    @PostMapping("human/delete")
    public SysResult<?> deleteDigitalHuman(HttpServletRequest request, @RequestBody List<Long> ids) {
        UserVo userVo = getCasLoginUser();
        Long boId = getLoginUserBoId(request);
        String userName = userVo.getShowName();

        try {
            return digitalHumanService.deleteDigitalHuman(ids, boId, userName);
        } catch (RuntimeException e) {
            logger.error("删除数字人异常：{}", e.getMessage());
            return SysResult.fail("删除数字人异常");
        }
    }

    /**
     * 5、管理：详情询接口
     * @param request request
     * @param id 数字人id
     * @return 详情
     */
    @GetMapping("human/{id}/info")
    public SysResult<?> getDigitalHuman(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人 id={}", boId, id);
        DigitalHuman human = digitalHumanService.getHumanOfManage(id);
        if (null == human) {
            return SysResult.fail("不存在此数字人");
        }
        //appkey脱敏
//        human.setAppKey(DesensitizedUtils.desensitizedStr(human.getAppKey(), 8, 4));
        return SysResult.success(human);
    }

    /**
     * 将数字人注册到 UniSphere，并写入 human_external_binding（binding_type=UniSphere）。
     *
     * @param humanId 数字人主键
     */
    @PostMapping("human/{humanId}/registerUniSphere")
    public SysResult<?> registerHumanToUniSphere(HttpServletRequest request, @PathVariable Long humanId) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("registerHumanToUniSphere humanId={}, boId={}", humanId, boId);
        return digitalHumanService.registerHumanToUniSphere(humanId, boId, getCookie(request));
    }

//    /**
//     * 6、管理：冻结接口
//     * @param request request
//     * @param id 数字人id
//     * @return 数字人列表
//     */
//    @PostMapping("human/{id}/freeze")
//    public SysResult<List<DigitalHuman>> updateFreezeDigitalHuman(HttpServletRequest request, @PathVariable Long id) {
//        Long boId = getLoginUserBoId(request);
//        logger.info("用户 {} 查询数字人 id={}", boId, id);
//        DigitalHuman human = digitalHumanService.getHumanCache(id);
//        if (null == human) {
//            return SysResult.fail("不存在此数字人");
//        }
//        return SysResult.success(human);
//    }

    /**
     * 编辑数字人形象
     * @param humanAppearanceParam
     * @return
     */
    @PostMapping("human/updateAppearance")
    public SysResult<?> updateDigitalHumanAppearance(@RequestBody HumanAppearanceParam humanAppearanceParam) {
        logger.info("更新数字人外形， param:【{}】", humanAppearanceParam);
        UserVo userVo = getCasLoginUser();
        try {
            return digitalHumanService.addOrUpdateHumanAppearance(humanAppearanceParam, Long.valueOf(userVo.getBoId()));
        } catch (RuntimeException e) {
            logger.error("更新数字人外形异常：{}", e.getMessage());
            return SysResult.fail("更新数字人外形异常");
        }
    }

    /**
     * 管理：数字人形象
     * @param request request
     * @param id 数字人id
     * @return 详情
     */
    @GetMapping("human/{id}/appearance/info")
    public SysResult<?> getHumanAppearanceInfo(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人 id={}", boId, id);
        HumanAppearanceParam appearanceParam = digitalHumanService.getHumanManageAppearance(id);
        return SysResult.success(appearanceParam);
    }

    /**
     * 数字人所有声音配置
     * @param request
     * @return
     */
    @GetMapping("human/all/voiceConfig")
    public SysResult<?> getAllVoiceConfig(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        logger.info("查询数字人声音配置，boId:【{}】", boId);
        List<VoiceConfig> voiceConfigs = voiceService.selectAllVoiceConfig();
        return SysResult.success(voiceConfigs);
    }


    /**
     * 3、管理：编辑知识库召回类型
     * @param digitalHuman 数字人参数
     * @return 数字人
     */
    @PutMapping("human/knowledge/update")
    public SysResult<?> updateDigitalHumanKnowledgeType(@RequestBody DigitalHuman digitalHuman) {
        UserVo userVo = getCasLoginUser();
        digitalHuman.getParams().put("userId",userVo.getBoId());
        digitalHuman.getParams().put("userName",userVo.getShowName());
        try {
            return digitalHumanService.updateDigitalHumanKnowledgeType(digitalHuman);
        } catch (RuntimeException e) {
            logger.error("编辑知识库召回类型异常：{}", e.getMessage());
            return SysResult.fail("编辑知识库召回类型异常");
        }
    }
    
    /**
     * 数字人通道绑定可选功能字典（多选）
     */
    @GetMapping("human/channel/feature/options")
    public SysResult<?> listChannelFeatureOptions() {
        return SysResult.success(DigitalHumanChannelFeatureEnum.toOptionList());
    }

    /**
     * 查询数字人绑定通道列表
     */
    @GetMapping("human/{id}/channel/list")
    public SysResult<?> getHumanChannelList(@PathVariable Long id) {
        try {
            return SysResult.success(digitalHumanChannelService.listByHumanId(id));
        } catch (RuntimeException e) {
            logger.error("查询数字人通道列表异常：{}", e.getMessage(), e);
            return SysResult.fail("查询数字人通道列表异常");
        }
    }

    /**
     * 全量保存数字人绑定通道
     */
    @PostMapping("human/{id}/channel/save")
    public SysResult<?> saveHumanChannels(
            HttpServletRequest request,
            @PathVariable Long id,
            @RequestBody DigitalHumanChannelSaveParam param) {
        Long boId = getLoginUserBoId(request);
        try {
            return digitalHumanChannelService.saveChannels(id, param, boId);
        } catch (RuntimeException e) {
            logger.error("保存数字人通道异常：{}", e.getMessage(), e);
            return SysResult.fail("保存数字人通道异常");
        }
    }

    /**
     * 获取数字人所有语言版本
     *
     * @param id 数字人ID
     * @return 多语言列表
     */
    @GetMapping("human/{id}/i18n")
    public SysResult<?> getHumanI18nList(@PathVariable Long id) {
        try {
            List<DigitalHumanI18n> i18nList = digitalHumanI18nService.getHumanI18nList(id);
            return SysResult.success(i18nList);
        } catch (RuntimeException e) {
            logger.error("获取数字人多语言列表异常：{}", e.getMessage(), e);
            return SysResult.fail("获取数字人多语言列表异常");
        }
    }
    
    /**
     * 保存或更新多语言数据
     *
     * @param id 数字人ID
     * @param i18n 多语言数据
     * @return 成功/失败
     */
    @PostMapping("human/{id}/i18n")
    public SysResult<?> saveOrUpdateHumanI18n(
            @PathVariable Long id,
            @RequestBody DigitalHumanI18n i18n) {
        try {
            // 参数校验
            if (i18n == null) {
                return SysResult.fail("多语言数据不能为空");
            }
            if (i18n.getLanguageCode() == null || i18n.getLanguageCode().trim().isEmpty()) {
                return SysResult.fail("语言代码不能为空");
            }
            
            boolean success = digitalHumanI18nService.saveOrUpdateHumanI18n(id, i18n);
            if (success) {
                return SysResult.success();
            } else {
                return SysResult.fail("保存多语言数据失败");
            }
        } catch (RuntimeException e) {
            logger.error("保存或更新数字人多语言数据异常：{}", e.getMessage(), e);
            return SysResult.fail("保存或更新数字人多语言数据异常");
        }
    }
    
    /**
     * 删除多语言数据
     *
     * @param id 数字人ID
     * @param languageCode 语言代码
     * @return 成功/失败
     */
    @DeleteMapping("human/{id}/i18n/{languageCode}")
    public SysResult<?> deleteHumanI18n(
            @PathVariable Long id,
            @PathVariable String languageCode) {
        try {
            // 参数校验
            if (languageCode == null || languageCode.trim().isEmpty()) {
                return SysResult.fail("语言代码不能为空");
            }
            
            boolean success = digitalHumanI18nService.deleteHumanI18n(id, languageCode);
            if (success) {
                return SysResult.success();
            } else {
                return SysResult.fail("删除多语言数据失败");
            }
        } catch (RuntimeException e) {
            logger.error("删除数字人多语言数据异常：{}", e.getMessage(), e);
            return SysResult.fail("删除数字人多语言数据异常");
        }
    }
}
