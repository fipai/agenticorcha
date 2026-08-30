package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.VoiceTypeEnum;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.IdUtils;
import com.nxin.chatbot.digital.cache.CommandCacheService;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.CommandGroup;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanI18n;
import com.nxin.chatbot.digital.domain.HumanExternalBinding;
import com.nxin.chatbot.digital.domain.HumanAppearance;
import com.nxin.chatbot.common.utils.LanguageUtils;
import com.nxin.chatbot.digital.domain.PublicAccountParam;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.HumanAppearanceParam;
import com.nxin.chatbot.digital.domain.voice.AppConfig;
import com.nxin.chatbot.digital.domain.voice.VoiceConfig;
import com.nxin.chatbot.digital.service.CacheManageService;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.service.HumanExternalBindingService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.vo.DigitalHumanAccountBriefVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.dao.DigitalHumanChannelDao;
import com.nxin.chatbot.digital.vo.HumanChannelCountRow;
import com.nxin.chatbot.digital.vo.HumanUniSphereExternalRow;
import com.nxin.chatbot.digital.vo.FunctionWorkState;
import com.nxin.chatbot.llm.kimi.service.AsyncKimiService;
import com.nxin.chatbot.system.dao.SysDictDataDao;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.chatbot.system.dto.MenuPermissionDTO;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.CommonUtils;
import cn.dbn.userCenter.client.UserCenterClient;
import cn.dbn.userCenter.domain.ActionResult;
import cn.dbn.userCenter.domain.OrgDetail;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;


/**
 * 数字人服务
 *
 * @author slj
 * @date 2023/08/09 10:44
 **/
@Service
@Slf4j
public class DigitalHumanServiceImpl implements DigitalHumanService {

    @Value("${flow.reply.url:}")
    private String flowReplyUrl;
    @Value("${chatbot.auth.setting:}")
    private String chatbotAuthSetting;
    @Value("${chatBot.whitelist:}")
    private String whiteList;

    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanServiceImpl.class);

    @Resource
    private RedisCache redisCache;

    @Resource
    private DigitalHumanDao digitalHumanDao;

    @Resource
    private DigitalHumanCommandGroupDao digitalHumanCommandGroupDao;
    @Resource
    private ZntServiceProperties zntServiceProperties;

    @Resource
    private QlwApiService qlwApiService;
    @Resource
    private AsyncKimiService asyncKimiService;
    @Resource
    private DigitalFunctionDao digitalFunctionDao;
    @Resource
    private SysDictDataDao sysDictDataDao;
    @Resource
    private HumanAppearanceDao humanAppearanceDao;
    @Resource
    private VoiceCofigDao voiceCofigDao;
    @Resource
    private CommandCacheService commandCacheService;
    @Resource
    private DigitalHumanKnowledgeServiceImpl digitalHumanKnowledgeService;
    @Resource
    private CommandGroupDao commandGroupDao;
    
    @Resource
    private DigitalHumanI18nDao digitalHumanI18nDao;

    @Resource
    private HumanExternalBindingDao humanExternalBindingDao;

    @Resource
    private HumanExternalBindingService humanExternalBindingService;

    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;

    @Resource
    private CacheManageService cacheManageService;

    @Resource
    private DigitalHumanChannelService digitalHumanChannelService;

    @Resource
    private DigitalHumanChannelDao digitalHumanChannelDao;
    @Resource
    private UserCenterClient userCenterClient;

    /**
     * 1、管理：列表查询接口
     *
     * @param digitalHuman 参数
     * @return 列表
     */
    @Override
    public SysResult<?> getManageDigitalHumanList(DigitalHuman digitalHuman) {
        // 列表筛选：权限中心功能 id 去空白，避免仅空格误参与 EXISTS
        if (digitalHuman.getUniSphereExternalId() != null) {
            String ext = digitalHuman.getUniSphereExternalId().trim();
            digitalHuman.setUniSphereExternalId(ext.isEmpty() ? null : ext);
        }

        int count = digitalHumanDao.getDigitalHumanListCountTotal(digitalHuman);
        List<DigitalHuman> list = new ArrayList<>();
        if (count > 0) {
            list = digitalHumanDao.getDigitalHumanList(digitalHuman);
            List<Long> humanIdList = list.stream().map(DigitalHuman::getId).filter(Objects::nonNull).toList();
            // 绑定技能
            List<FunctionSimpleDetailVo> batchList = digitalFunctionDao.batchGetFunctionList(humanIdList);
            Map<Long, List<FunctionSimpleDetailVo>> functionByHumanId = batchList.stream()
                .collect(Collectors.groupingBy(FunctionSimpleDetailVo::getHumanId));
            // 权限中心 UniSphere external_id（独立 SQL，避免塞进主列表查询）
            Map<Long, String> uniSphereByHumanId = Collections.emptyMap();
            Map<Long, Integer> channelCountByHumanId = Collections.emptyMap();
            if (!humanIdList.isEmpty()) {
                List<HumanUniSphereExternalRow> uniRows =
                    digitalHumanDao.selectManageListUniSphereExternalIdByHumanIds(humanIdList);
                uniSphereByHumanId = uniRows.stream().filter(r -> r.getHumanId() != null)
                    .collect(Collectors.toMap(HumanUniSphereExternalRow::getHumanId,
                        HumanUniSphereExternalRow::getUniSphereExternalId, (a, b) -> a));
                List<HumanChannelCountRow> channelCountRows =
                    digitalHumanChannelDao.selectChannelCountByHumanIds(humanIdList);
                channelCountByHumanId = channelCountRows.stream()
                    .filter(r -> r.getHumanId() != null && r.getChannelCount() != null)
                    .collect(Collectors.toMap(HumanChannelCountRow::getHumanId,
                        HumanChannelCountRow::getChannelCount, (a, b) -> a));
            }
            Map<Long, String> enterpriseNameById = resolveEnterpriseNames(list);
            for (DigitalHuman human : list) {
                Long hid = human.getId();
                human.setFunctionList(functionByHumanId.get(hid));
                human.setUniSphereExternalId(uniSphereByHumanId.get(hid));
                human.setChannelCount(channelCountByHumanId.getOrDefault(hid, 0));
                Long eid = human.getEnterpriseId();
                if (eid != null && eid > 0) {
                    human.setEnterpriseName(enterpriseNameById.get(eid));
                }
            }
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    /**
     * 本页去重查询用户中心组织名称（失败不影响列表主路径）。
     */
    private Map<Long, String> resolveEnterpriseNames(List<DigitalHuman> list) {
        if (CollectionUtils.isEmpty(list)) {
            return Collections.emptyMap();
        }
        Set<Long> ids = list.stream()
            .map(DigitalHuman::getEnterpriseId)
            .filter(id -> id != null && id > 0)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> names = new HashMap<>(ids.size());
        for (Long orgId : ids) {
            try {
                ActionResult<OrgDetail> result = userCenterClient.getOrgDetail(orgId);
                if (result != null && result.getData() != null
                    && StringUtils.isNotBlank(result.getData().getName())) {
                    names.put(orgId, result.getData().getName().trim());
                }
            } catch (RuntimeException e) {
                logger.warn("列表补全企业名称失败 enterpriseId={}", orgId, e);
            }
        }
        return names;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> registerHumanToUniSphere(Long humanId, Long operatorBoId, String cookieHeader) {
        if (humanId == null) {
            return SysResult.fail("humanId不能为空");
        }
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human == null) {
            return SysResult.fail("数字人不存在");
        }
        if (StringUtils.isEmpty(human.getCode())) {
            return SysResult.fail("数字人 code 为空，无法注册");
        }
        List<HumanExternalBinding> existed = humanExternalBindingDao.selectActiveListByHumanIdAndBindingType(humanId,
            ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (!CollectionUtils.isEmpty(existed)) {
            return SysResult.fail("该数字人已注册 UniSphere，externalId=" + existed.getFirst().getExternalId());
        }
        SysResult<?> archResult = architecturePrivilegesService.invokeUniSphereRegisterForDigitalHuman(human, humanId,
            operatorBoId, cookieHeader);
        if (!archResult.isSuccess()) {
            return archResult;
        }
        JSONObject data = (JSONObject) archResult.getData();
        if (data == null) {
            return SysResult.fail("注册返回数据为空");
        }
        String externalId = data.getString("uniSphereExternalId");
        if (StringUtils.isEmpty(externalId)) {
            return SysResult.fail("注册返回缺少外部主键");
        }
        Integer maxSort = humanExternalBindingDao.getMaxSort(humanId,
            ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        HumanExternalBinding row = new HumanExternalBinding();
        row.setHumanId(humanId);
        row.setBindingType(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        row.setExternalId(externalId);
        row.setSort(maxSort == null ? 1 : maxSort + 1);
        row.setRemark("UniSphere function-register (human)");
        row.setStatus(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL);
        row.setCreateBy(operatorBoId);
        row.setUpdateBy(operatorBoId);
        humanExternalBindingDao.insertSelective(row);
        if (row.getId() == null) {
            log.error("registerHumanToUniSphere insert 未回填主键, humanId={}", humanId);
            return SysResult.fail("本地绑定写入异常");
        }
        deleteHumanCache(humanId);
        JSONObject out = new JSONObject();
        out.put("bindingId", row.getId());
        out.put("uniSphereExternalId", externalId);
        return SysResult.success(out);
    }

    /**
     * 2、管理：新增接口
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addDigitalHuman(DigitalHuman digitalHuman) {
        Long boId = Long.parseLong(digitalHuman.getParams().get("userId").toString());
        String userName = (String) digitalHuman.getParams().get("userName");
        //1.参数校验
        if (StringUtils.isEmpty(digitalHuman.getName())
                || StringUtils.isEmpty(digitalHuman.getDefinition())
                || null == digitalHuman.getAccountId()
        ) {
            return SysResult.fail("参数不正确：name definition accountId 等参数不能为空");
        }
        //2.code 重复校验
        //2.1 code 生成
        Long value = redisCache.increment(RedisConstants.CODE_PREFIX, 1L);
        String suffix = Long.toString(value);
        if (value < 9999) {
            //左补齐
            suffix = StringUtils.padl(suffix, 4, '0');
        }
        String code = IdUtils.randomCode(ConstantsSystem.HUMAN_CODE_PREFIX + digitalHuman.getType(), suffix);
        //2.2 校验绑定公众号
        if (null != digitalHuman.getAccountId() && 0 != digitalHuman.getAccountId()) {
            int countExist = digitalHumanDao.getDigitalHumanCountByAccountId(digitalHuman.getAccountId(), digitalHuman.getId());
            if (countExist > 0) {
                return SysResult.fail("此公众号已绑定数字人，新增失败！");
            }
        }
        //3.0 补充参数
        digitalHuman.setCode(code);
        digitalHuman.setCreateBy(boId);
        digitalHuman.setUpdateBy(boId);
        digitalHuman.setCreateName(userName);
        digitalHuman.setUpdateName(userName);
        // 通道由「通道管理」Tab 维护，新建时尚未绑定，bot_id 置 0 满足非空约束
        if (digitalHuman.getBotId() == null || digitalHuman.getBotId() <= 0) {
            digitalHuman.setBotId(0L);
        }
        //4.0 新增
        int num = digitalHumanDao.insertSelective(digitalHuman);
        if (num == 1) {
            LoggerFactory.getLogger("business").info("用户：{}，新增数字人：{}", boId, digitalHuman);
            // 5.0 新增分类关系
            if (null != digitalHuman.getGroupIds() && !digitalHuman.getGroupIds().isEmpty()) {
                Map<Long, CommandGroup> groupInfoMap = commandGroupDao.selectByGroupIdList(digitalHuman.getGroupIds());
                if (!CollectionUtils.isEmpty(groupInfoMap)) {
                    List<CommandGroup> groupList = groupInfoMap.values().stream().toList();
                    digitalHumanCommandGroupDao.insertCommonCommandOfBatch(digitalHuman.getId(), groupList, boId);
                }
            }
            // 5.1 绑定公众号
            if (null != digitalHuman.getAccountId() && 0 != digitalHuman.getAccountId()) {
                bindingAccount(digitalHuman.getAccountId(), digitalHuman.getId(), true);
            }
            //6.0 创建缓存
            deleteHumanCache(digitalHuman.getId());
            // 删除缓存
            this.delCacheOfHumanAllCode();
            this.deleteAccountAndHumanCodeMapCache();
            //头像缓存
            this.deleteHumanFigureMapCache();
            return SysResult.success("新增成功");
        }
        return SysResult.fail("新增失败");
    }

    /**
     * 3、管理：编辑接口
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateDigitalHuman(DigitalHuman digitalHuman) {
        Long boId = Long.parseLong(digitalHuman.getParams().get("userId").toString());
        String userName = (String) digitalHuman.getParams().get("userName");
        //1.参数校验
        Long id = digitalHuman.getId();
        if (null == id) {
            return SysResult.fail("参数不正确：数字人id不能为空");
        }
        //2.1 校验数字人
        DigitalHuman exist = digitalHumanDao.selectByPrimaryKey(id);
        if (null == exist) {
            return SysResult.fail("数字人不存在不能修改");
        }
        //2.2 校验绑定公众号
        if (null != digitalHuman.getAccountId() && !digitalHuman.getAccountId().equals(exist.getAccountId()) && 0 != digitalHuman.getAccountId()) {
            int countExist = digitalHumanDao.getDigitalHumanCountByAccountId(digitalHuman.getAccountId(), digitalHuman.getAccountId());
            if (countExist > 0) {
                return SysResult.fail("此公众号已绑定数字人，不能修改！");
            }
        }

//        if (exist.getType() == HumanType.INDIVIDUAL.getId() && boId != exist.getCreateBy()) {
//            return SysResult.fail("不能修改他人创建的个人类型数字人");
//        }
//
//        if (exist.getType() == HumanType.ENTERPRISE.getId()) {
//            if (null == digitalHuman.getEnterpriseId() || digitalHuman.getEnterpriseId() != exist.getEnterpriseId())
//            return SysResult.fail("不能修改其它企业创建的企业类型数字人");
//        }

        //3.补充参数（通道相关字段由「通道管理」Tab 维护，基础信息更新不覆盖）
        digitalHuman.setUpdateBy(boId);
        digitalHuman.setUpdateName(userName);
        digitalHuman.setUpdateTime(new Date());
        digitalHuman.setVoiceCode(getVoiceCode(digitalHuman.getVoice()));
        digitalHuman.setBotId(exist.getBotId());
        digitalHuman.setRoleType(exist.getRoleType());
        digitalHuman.setModelName(exist.getModelName());
        digitalHuman.setScenario(exist.getScenario());
        digitalHuman.setTemperature(exist.getTemperature());
        digitalHuman.setAppKey(exist.getAppKey());
        //4.0 修改
        int num = digitalHumanDao.updateByPrimaryKeySelective(digitalHuman);
        if (num >= 0) {
            LoggerFactory.getLogger("business").info("用户：{}，修改数字人：{}", boId, digitalHuman);

            // 5.0 修改分类关系
            if (null != digitalHuman.getGroupIds()) {
                digitalHumanCommandGroupDao.deleteById(digitalHuman.getId());
                if (!digitalHuman.getGroupIds().isEmpty()) {
                    Map<Long, CommandGroup> groupInfoMap = commandGroupDao.selectByGroupIdList(digitalHuman.getGroupIds());
                    if (!CollectionUtils.isEmpty(groupInfoMap)) {
                        List<CommandGroup> groupList = groupInfoMap.values().stream().toList();
                        digitalHumanCommandGroupDao.insertCommonCommandOfBatch(digitalHuman.getId(), groupList, boId);
                    }
                }
            }
            if (null != digitalHuman.getAccountId() && !digitalHuman.getAccountId().equals(exist.getAccountId())) {
                //取消
                if (0 != exist.getAccountId()) {
                    bindingAccount(exist.getAccountId(), exist.getId(), false);
                }
                // 绑定新的
                if (null != digitalHuman.getAccountId() && 0 != digitalHuman.getAccountId()) {
                    bindingAccount(digitalHuman.getAccountId(), digitalHuman.getId(), true);
                }

            }
            if (null != digitalHuman.getAccountId() && !digitalHuman.getAccountId().equals(exist.getAccountId()) && 0 == digitalHuman.getAccountId()) {
                setHumanCacheByAccountId(exist.getAccountId(), false);
            }
            if (null != digitalHuman.getAccountId() && 0 != digitalHuman.getAccountId()) {
                setHumanCacheByAccountId(digitalHuman.getAccountId(), true);
            }
            //6.0 修改缓存（含 account_id 变更前旧值）
            deleteHumanAccountIdBriefListCache(exist.getAccountId());
            deleteHumanCache(id);
            if (null != digitalHuman.getAppKey() && !digitalHuman.getAppKey().equals(exist.getAppKey())) {
                asyncKimiService.deleteHumanKimiFile(exist);
            }
            //头像缓存
            this.deleteHumanFigureMapCache();
            // code 缓存
            this.delCacheOfHumanAllCode();
            this.deleteAccountAndHumanCodeMapCache();
            // 指令缓存
            commandCacheService.deleteCacheByHuman(exist);
            return SysResult.success("修改成功");
        }
        return SysResult.fail("修改失败");
    }

    /**
     * 4、管理：删除接口
     *
     * @param ids      数字人id
     * @param boId     用户id
     * @param userName userName
     * @return 删除信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteDigitalHuman(List<Long> ids, Long boId, String userName) {
        //1.0 校验 --管理的校验减弱

        //2.0 取消公众号绑定的--调用接口
        unbindingAccountByIds(ids);
        //2.1 删除
        int count = digitalHumanDao.deleteByIds(ids, boId, userName);
        if (count >= 0) {
            LoggerFactory.getLogger("business").info("用户：{}，删除数字人：{}", boId, ids);
            //2.2 删除缓存
            deleteHumanCacheKeys(ids);
            for (Long humanId : ids) {
                cacheManageService.deleteFunctionApiCache(humanId);
            }
            // 删除缓存
            this.delCacheOfHumanAllCode();
            this.deleteAccountAndHumanCodeMapCache();
            //头像缓存
            this.deleteHumanFigureMapCache();
            return SysResult.success("删除成功");
        }
        return SysResult.fail("删除失败");
    }


    @Override
    public DigitalHuman getHumanCache(Long id) {
        DigitalHuman human = redisCache.getCacheObject(getHumanCacheKey(id));
        if (null == human) {
            human = digitalHumanDao.selectByPrimaryKey(id);
            if (null != human) {
                // 注意这里开通了再设置flowReplyUrl(有的地方直接根据这个地址判断是否支持流式回复)
                this.assembleFlowReplyUrl(human);
                this.assemblePortalAppearance(human);
                this.handleVoiceDetail(human);
                redisCache.setCacheObject(getHumanCacheKey(id), human);
                return human;
            }
            return null;
        }
        return human;
    }
    @Override
    public DigitalHuman getHumanOfManage(Long id) {
       DigitalHuman human = digitalHumanDao.selectExcludeAppearance(id);
        if (null != human) {
            human.setAppearanceList(humanAppearanceDao.selectAllSimpleByHumanId(id));
            return human;
        }
        return human;
    }

    @Override
    public SysResult addOrUpdateHumanAppearance(HumanAppearanceParam humanAppearanceParam, Long loginBoId) {
        Long humanId = humanAppearanceParam.getHumanId();
        if (null == humanId){
            log.warn("addOrUpdateHumanAppearance() humanId is null");
            return SysResult.fail("数字人id不能为空");
        }
        //2.1 校验数字人
        DigitalHuman exist = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == exist) {
            return SysResult.fail("数字人不存在不能修改");
        }
        DigitalHuman updateHuman = new DigitalHuman();
        updateHuman.setId(exist.getId());
        updateHuman.setUpdateTime(new Date());
        updateHuman.setUpdateBy(loginBoId);
        updateHuman.setPortraitUrl(humanAppearanceParam.getPortraitUrl());
        updateHuman.setImageType(humanAppearanceParam.getImageType());
        updateHuman.setImageUrl(humanAppearanceParam.getImageUrl());
        updateHuman.setWebVirtualImgUrl(humanAppearanceParam.getWebVirtualImgUrl());
        updateHuman.setAppVirtualImgUrl(humanAppearanceParam.getAppVirtualImgUrl());
        updateHuman.setPushImgUrl(humanAppearanceParam.getPushImgUrl());
        updateHuman.setBackgroundUrl(humanAppearanceParam.getBackgroundUrl());
        updateHuman.setCoverUrl(humanAppearanceParam.getCoverUrl());
        updateHuman.setPictureUrl(humanAppearanceParam.getPictureUrl());
        Long voiceId = humanAppearanceParam.getVoiceId();
        if (null == voiceId){
            return SysResult.fail("请选择语音");
        }
        // 处理语音
        assembleVoiceParam(voiceId, exist, updateHuman);
        int num = digitalHumanDao.updateByPrimaryKeySelective(updateHuman);
        log.info("更新数字人地址，humanId:{}，更新条数:{}",humanId, num);
        int appearanceNum = humanAppearanceDao.deleteByHumanId(humanId);
        log.info("删除数字人外形，humanId:{}，删除条数:{}",humanId, appearanceNum);
        List<HumanAppearance> appearanceList = humanAppearanceParam.getAppearanceList();
        if (!CollectionUtils.isEmpty(appearanceList)){
            Iterator<HumanAppearance> iterator = appearanceList.iterator();
            while (iterator.hasNext()){
                HumanAppearance next = iterator.next();
                String questionBackgroundColor = next.getQuestionBackgroundColor();
                String questionFontsColor = next.getQuestionFontsColor();
                String replyBackgroundColor = next.getReplyBackgroundColor();
                String replyFontsColor = next.getReplyFontsColor();
                String commonQuestionBackground = next.getCommonQuestionBackground();
                String commonQuestionBorder = next.getCommonQuestionBorder();
                String theme = next.getTheme();
                if (null == questionBackgroundColor && null == questionFontsColor
                        && null == replyFontsColor && null  == replyBackgroundColor
                        && null  == commonQuestionBackground && null  == commonQuestionBorder && null  == theme ){
                   iterator.remove();
                }
                next.setHumanId(humanId);
                next.setCreateBy(loginBoId);
                next.setUpdateBy(loginBoId);
            }
            if (!CollectionUtils.isEmpty(appearanceList)){
                humanAppearanceDao.insertOfBatch(appearanceList);
            }
        }
        // 数字人缓存
        this.deleteHumanCache(humanId);
        //头像缓存
        this.deleteHumanFigureMapCache();
        return SysResult.success();
    }


    @Override
    public HumanAppearanceParam getHumanManageAppearance(Long humanId) {
       DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == human) {
           throw new RuntimeException("数字人不存在");
        }
        HumanAppearanceParam humanAppearanceParam = new HumanAppearanceParam();
        BeanUtils.copyProperties(human, humanAppearanceParam);
        humanAppearanceParam.setAppearanceList(humanAppearanceDao.selectByHumanId(humanId));
        humanAppearanceParam.setVoiceConfigList(voiceCofigDao.selectAll());
        if (human.getVoice() != null) {
            Long voiceId = Long.valueOf(human.getVoice());
            humanAppearanceParam.setVoiceId(voiceId);
            VoiceConfig voiceConfig = voiceCofigDao.selectByPrimaryKey(voiceId);
            if (voiceConfig != null){
                humanAppearanceParam.setVoiceType(voiceConfig.getVoiceType());
            }
        }
        return humanAppearanceParam;
    }
    /**
     * 3、管理：编辑接口
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateDigitalHumanKnowledgeType(DigitalHuman digitalHuman) {
        Long boId = Long.parseLong(digitalHuman.getParams().get("userId").toString());
        String userName = (String) digitalHuman.getParams().get("userName");
        //1.参数校验
        Long id = digitalHuman.getId();
        if (null == id) {
            return SysResult.fail("参数不正确：数字id不能为空");
        }
        //2.1 校验数字人
        DigitalHuman exist = digitalHumanDao.selectByPrimaryKey(id);
        if (null == exist) {
            return SysResult.fail("数字人不存在不能修改");
        }
        DigitalHuman updateHuman = new DigitalHuman();
        updateHuman.setId(exist.getId());
        updateHuman.setKnowledgeType(digitalHuman.getKnowledgeType());
        digitalHuman.setUpdateBy(boId);
        digitalHuman.setUpdateName(userName);
        digitalHuman.setUpdateTime(new Date());
        //4.0 修改
        int num = digitalHumanDao.updateByPrimaryKeySelective(digitalHuman);
        digitalHumanKnowledgeService.deleteKnowledgeApiCache(exist.getId());
        if (num >= 0) {
            LoggerFactory.getLogger("business").info("用户：{}，修改数字人：{}", boId, digitalHuman);
            //6.0 修改缓存
            deleteHumanCache(id);
            return SysResult.success("修改成功");
        }
        return SysResult.fail("修改失败");
    }

    /**
     * ------------------------------------前台开始---------------------------------------
     * 前台：数字人列表
     *
     * @param digitalHuman 参数
     * @return 数字人列表
     */
    @Override
    public SysResult<?> getPortalDigitalHumanList(DigitalHuman digitalHuman) {
        Long enterpriseId = digitalHuman.getEnterpriseId();
        // 将企业id置空避免后续查询条件中使用
        digitalHuman.setEnterpriseId(null);
//        JSONObject res = new JSONObject(2);
//        res.put("countTotal", 0);
//        res.put("list", new ArrayList<>());
        // 企业为空 先走之前的逻辑 默认返回全部 等其他端补齐enterprise参数 再只返回有权限的
//        if (null == enterpriseId) {
//            logger.warn("查询企业的数字人列表，enterpriseId为空, params:【{}】", digitalHuman);
//            return SysResult.success(res);
//        }
        boolean whiteEnterprise = isWhiteEnterprise(enterpriseId);
        // 白名单企业默认拥有所有数字人
        if (whiteEnterprise) {
            return getWhiteEnterpriseBotList(digitalHuman);
        } else {
            return getOrdinaryEnterpriseBotList(digitalHuman, enterpriseId);
        }

    }

    @NotNull
    private SysResult<?> getOrdinaryEnterpriseBotList(DigitalHuman digitalHuman, Long enterpriseId) {
        JSONObject res = new JSONObject(2);
        res.put("countTotal", 0);
        res.put("list", new ArrayList<>());
        // 先查后台数据 因为有可能会过滤掉一部分
        List<DigitalHuman> pageList = digitalHumanDao.getPortalDigitalHumanListNoPage(digitalHuman);
        if (CollectionUtils.isEmpty(pageList)) {
            return SysResult.success(res);
        }
        List<DigitalHuman> allResultList = this.filterPermissionMenu(pageList, digitalHuman, enterpriseId);
        this.filterFarmFunction(allResultList, digitalHuman.getFarmId());
        int total = allResultList.size();
        List<DigitalHuman> list = CommonUtils.paginate(allResultList, digitalHuman.getPageNum(), digitalHuman.getPageSize());
        if (!CollectionUtils.isEmpty(list)) {
            list.forEach(this::assembleFlowReplyUrl);
        }
        res.put("countTotal", total);
        res.put("list", list);
        return SysResult.success(res);
    }

    @NotNull
    private SysResult<?> getWhiteEnterpriseBotList(DigitalHuman digitalHuman) {
        int count = digitalHumanDao.getPortalDigitalHumanListCountTotal(digitalHuman);
        List<DigitalHuman> list = new ArrayList<>();
        if (count > 0) {
            list = digitalHumanDao.getPortalDigitalHumanList(digitalHuman);
            list = this.filterFarmFunction(list, digitalHuman.getFarmId());
            if (!CollectionUtils.isEmpty(list)) {
                list.forEach(this::assembleFlowReplyUrl);
            }
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    /**
     * 场级功能过滤
     * @param list
     * @param farmId
     * @return
     */
    private List<DigitalHuman> filterFarmFunction(List<DigitalHuman> list, String farmId){
        if (CollectionUtils.isEmpty(list) || StringUtils.isBlank(farmId)){
            return list;
        }
        for (DigitalHuman human : list) {
            List<FunctionSimpleDetailVo> functionList = human.getFunctionList();
            if (CollectionUtils.isEmpty(functionList)) {
                continue;
            }
            List<FunctionSimpleDetailVo> resultList = functionList.stream().filter(item -> item.getIsFarmFunction() != null && item.getIsFarmFunction()).collect(Collectors.toList());
            human.setFunctionList(resultList);
        }
        return list;
    }

    /**
     * 是否是白名单企业
     *
     * @param enterpriseId enterpriseId
     * @return 是/否
     */
    private boolean isWhiteEnterprise(Long enterpriseId) {
        //TODO
        if (null == enterpriseId) {
            return true;
        }
        // 如果全部放开
        if (StringUtils.isNotBlank(chatbotAuthSetting)){
            JSONObject jsonObject = JSONObject.parseObject(chatbotAuthSetting, JSONObject.class);
            Boolean allEnterpriseEntranceShow = jsonObject.getBoolean("allEnterpriseEntranceShow");
            if (allEnterpriseEntranceShow!= null && allEnterpriseEntranceShow){
                List<Long> excludeEnterpriseList = jsonObject.getList("excludeEnterpriseList", Long.class);
                if (CollectionUtils.isEmpty(excludeEnterpriseList)){
                    return true;
                }
                if (!excludeEnterpriseList.contains(enterpriseId)){
                    return true;
                }
            }
        }
        if (StringUtils.isNotBlank(whiteList)) {
            String[] split = whiteList.split(",");
            return Stream.of(split).anyMatch(x -> enterpriseId.equals(Long.valueOf(x)));
        }
        return false;
    }


    @Override
    public SysResult<?> getPortalDigitalHumanAllBusinessType(Long boId) {
        return SysResult.success(digitalHumanDao.selectAllBusinessType(boId));
    }

    @Override
    public SysResult<?> getPortalAffiliateDigitalHumanBusinessType(Long boId, String humanCode) {
        return SysResult.success(digitalHumanDao.selectAffiliateBusinessType(humanCode));
    }

    /**
     * @param digitalHuman digitalHuman
     * @return 成功/失败
     */
    @Override
    public SysResult<?> addPortalDigitalHuman(DigitalHuman digitalHuman) {
        return null;
    }

    /**
     * @param digitalHuman digitalHuman
     * @return 成功/失败
     */
    @Override
    public SysResult<?> updatePortalDigitalHuman(DigitalHuman digitalHuman) {
        return null;
    }

    /**
     * @param ids      ids
     * @param boId     boId
     * @param userName userName
     * @return 成功/失败
     */
    @Override
    public SysResult<?> deletePortalDigitalHuman(List<Long> ids, Long boId, String userName) {
        return null;
    }

    /**
     * 5、前台：数字人详情
     *
     * @param id id
     * @return 数字人详情
     */
    @Override
    public DigitalHuman getPortalHumanCache(Long id) {
        return null;
    }

    /**
     * 6、前台：通过code获取数字人详情询接口
     *
     * @param code 数字人code
     * @return 详情
     */
    @Override
    public DigitalHuman getPortalDigitalHumanByCode(String code) {
        DigitalHuman res = redisCache.getCacheObject(RedisConstants.HUMAN_CODE_CACHE + code);
//        log.info("缓存key={},数据{}", RedisConstants.HUMAN_CODE_CACHE + code, res);
        if (null == res) {
            res = digitalHumanDao.getDigitalHumanByCode(code);
            if (res != null){
                // 注意这里开通了再设置flowReplyUrl(有的地方直接根据这个地址判断是否支持流式回复)
                this.assembleFlowReplyUrl(res);
                // 形象
                this.assemblePortalAppearance(res);
                this.handleVoiceDetail(res);
            }
            redisCache.setCacheObject(RedisConstants.HUMAN_CODE_CACHE + code, res, 180, TimeUnit.MINUTES);
        }
        return res;
    }

    /**
     * 7、前台：通过公众号获取数字人详情
     *
     * @param accountId accountId
     * @return 数字人详情
     */
    @Override
    public DigitalHuman getPortalDigitalHumanByAccountId(Long accountId) {

        DigitalHuman exist = getDigitalHumanCacheByAccountId(accountId);

        if (null != exist) {
            //TODO 调整返回结果
//            DigitalHuman res = new DigitalHuman();
            exist.setLogicData(null);
            exist.setDefinition(null);
            exist.setUpdateBy(null);
            this.handleVoiceDetail(exist);
            return exist;
        }
        return null;
    }
    @Override
    public SysResult<?> getPortalDigitalHumanAllCodeList() {
        try {
            List<Object> codeList = getAllCodeListWithCache();
            return SysResult.success(codeList);
        } catch (RuntimeException e) {
            logger.error("getPortalDigitalHumanAllCodeList() error, msg:【{}】", e.getMessage());
            return SysResult.fail("获取数字人code列表异常！");
        }
    }
    /**
     * 11、通过传入的公众号id 匹配数字人 并校验企联网权限
     * @param publicAccountParam publicAccountParam
     * @return SysResult
     */
    @Override
    public SysResult<?> getAuthorizedAccountList(PublicAccountParam publicAccountParam){
        List<Long> accountIdList = publicAccountParam.getAccountIdList();
        if (CollectionUtils.isEmpty(accountIdList)){
            return SysResult.success(new ArrayList<>());
        }
        Long enterpriseId = publicAccountParam.getEnterpriseId();
        // 白名单直接返回所有
        boolean whiteEnterprise = isWhiteEnterprise(enterpriseId);
        if (whiteEnterprise){
            logger.info("enterpriseId:[{}]是白名单企业，如果绑定了数字人 则返回", enterpriseId);
            // 没有绑定任何公众号则返回空
            Map<String, String> accountHumanCodeMap = getAccountHumanCodeMap();
            if (CollectionUtils.isEmpty(accountHumanCodeMap)){
                return SysResult.success(new ArrayList<>());
            }
            List<Long> resultList = new ArrayList<>();
            for (Long accountId : accountIdList) {
                // 绑定了就返回
                String s = accountHumanCodeMap.get(accountId.toString());
                if (StringUtils.isNotBlank(s)){
                    resultList.add(accountId);
                }
            }
            return SysResult.success(resultList);
        }
        Long boId = publicAccountParam.getBoId();
        Map<String, String> accountHumanCodeMap = getAccountHumanCodeMap();
        if (CollectionUtils.isEmpty(accountHumanCodeMap)){
            return SysResult.success(new ArrayList<>());
        }
        List<String> humanCodeList = new ArrayList<>();
        for (Long accountId : accountIdList) {
            String humanCode = accountHumanCodeMap.get(accountId.toString());
            if (StringUtils.isNotBlank(humanCode)){
                humanCodeList.add(humanCode);
            }
        }
        Map<String, MenuPermissionDTO> menuPermissionDTOMap = qlwApiService.getAuthorizedMenuCodeMap(boId, enterpriseId, humanCodeList);
        if (CollectionUtils.isEmpty(menuPermissionDTOMap)){
            return SysResult.success(new ArrayList<>());
        }
        List<Long> resultList = new ArrayList<>();
        for (Long accountId : accountIdList) {
            String code = accountHumanCodeMap.get(accountId.toString());
            MenuPermissionDTO menuPermissionDTO = menuPermissionDTOMap.get(code);
            if (menuPermissionDTO!=null){
                resultList.add(accountId);
            }
        }
        return SysResult.success(resultList);
    }


    /**
     * 12、查找 轮次功能状态
     *
     * @param code    数字人code
     * @param roundId 轮次id
     * @return 轮次状态
     */
    @Override
    public SysResult<?> getHumanRoundFunctionState(String code, String roundId) {

        ArrayList<FunctionWorkState> functionWorkList = new ArrayList<>(1);
        FunctionDetail functionWorking = redisCache.getCacheObject(RedisConstants.getRoundFunctionKey(roundId));
        if (null == functionWorking) {
            logger.info("【轮次功能状态】roundId:[{}] 没有进行中的功能", roundId);
            return SysResult.success(functionWorkList);
        }

        DigitalHuman digitalHumanExist = digitalHumanDao.getDigitalHumanByCode(code);
        if (null == digitalHumanExist) {
            logger.info("【轮次功能状态】数字人:[{}] 不存在", roundId);
            return SysResult.success(functionWorkList);
        }
        if (null != digitalHumanExist.getFunctionList() && !digitalHumanExist.getFunctionList().isEmpty()) {
            for (FunctionSimpleDetailVo item : digitalHumanExist.getFunctionList()) {
                if (item.getFunctionCode().equals(functionWorking.getCode())) {
                    FunctionWorkState functionWorkState = new FunctionWorkState();
                    functionWorkState.setId(item.getId());
                    functionWorkState.setFunctionCode(item.getFunctionCode());
                    functionWorkState.setFunctionName(item.getFunctionName());
                    functionWorkList.add(functionWorkState);
                }
            }
        }
        return SysResult.success(functionWorkList);
    }

    /**
     * 13、前台: 附属数字人列表
     *
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @Override
    public SysResult<?> getPortalDigitalHumanAffiliateList(DigitalHuman digitalHuman) {
        //1、参数校验
        if (null == digitalHuman || StringUtils.isEmpty(digitalHuman.getCode())) {
            return SysResult.fail("参数为空 code 不能为空");
        }
        DigitalHuman digitalHumanExist = digitalHumanDao.getDigitalHumanByCode(digitalHuman.getCode());
        if (null == digitalHumanExist) {
            return SysResult.fail("数字人不存在！");
        }
        if (null == digitalHuman.getListShow()) {
//            digitalHuman.setListShow(true);
        }
        digitalHuman.setListShow(null);
        int count = digitalHumanDao.getDigitalHumanAffiliateListByHumanCodeCountTotal(digitalHuman);
        List<DigitalHuman> list = new ArrayList<>();
        if (count > 0) {
            //2、获取附属数字人列表
            list  = digitalHumanDao.getDigitalHumanAffiliateListByHumanCode(digitalHuman);
            if (!CollectionUtils.isEmpty(list)) {
                list.forEach(this::assembleFlowReplyUrl);
            }
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    @Override
    public List<DigitalHuman> getHumanAllAffiliate(String humanCode) {
        // 获取附属数字人列表
        DigitalHuman param = new DigitalHuman();
        param.setPageNum(1);
        param.setPageSize(1000);
        param.setCode(humanCode);
        List<DigitalHuman> list = digitalHumanDao.getDigitalHumanAffiliateListByHumanCode(param);
        if (!CollectionUtils.isEmpty(list)) {
            list.forEach(this::assembleFlowReplyUrl);
        }
        return list;
    }
    /**
     * 13、前台: 附属数字人列表
     *
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @Override
    public SysResult<?> getPortalDigitalHumanAffiliateListV2(DigitalHuman digitalHuman) {
        //1、参数校验
        if (null == digitalHuman || StringUtils.isEmpty(digitalHuman.getCode())) {
            return SysResult.fail("参数为空 code 不能为空");
        }
        DigitalHuman digitalHumanExist = digitalHumanDao.getDigitalHumanByCode(digitalHuman.getCode());
        if (null == digitalHumanExist) {
            return SysResult.fail("数字人不存在！");
        }
        if (null == digitalHuman.getListShow()) {
//            digitalHuman.setListShow(true);
        }
        digitalHuman.setListShow(null);
        int count = digitalHumanDao.getDigitalHumanAffiliateListByHumanCodeCountTotal(digitalHuman);
        List<DigitalHuman> list = new ArrayList<>();
        Integer pageNum = digitalHuman.getPageNum();
        String businessType = digitalHuman.getBusinessType();
        if (pageNum != null && pageNum == 0 && StringUtils.isBlank(businessType)) {
            list.add(digitalHumanExist);
        }
        if (count > 0) {
            //2、获取附属数字人列表
            List<DigitalHuman> affiliateListByHumanCode = digitalHumanDao.getDigitalHumanAffiliateListByHumanCode(digitalHuman);
            if (!CollectionUtils.isEmpty(affiliateListByHumanCode)) {
                list.addAll(affiliateListByHumanCode);
            }
            if (!CollectionUtils.isEmpty(list)) {
                list.forEach(this::assembleFlowReplyUrl);
            }
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    @Override
    public SysResult<?> getPortalDigitalHumanAffiliateListByArchitecturePermission(FunctionAIBrainParam param,
        Long userId, Long groupId) {
        if (param == null || StringUtils.isEmpty(param.getCode())) {
            return SysResult.fail("参数为空 code 不能为空");
        }
        if (groupId == null) {
            return SysResult.fail("集团id不能为空");
        }
        // 1. 架构「数字人挂载树」下 privilege 节点 id，与 human_external_binding.external_id 同源（skillConfig.humanCategoryRels）
        List<JSONObject> privilegeNodes =
            architecturePrivilegesService.listUserArchitectureHumanPrivilegesWithCache(userId, groupId,
                "getPortalDigitalHumanAffiliateListByArchitecturePermission");
        if (CollectionUtils.isEmpty(privilegeNodes)) {
            return SysResult.success(Collections.emptyList());
        }
        Set<String> permittedExternalIds = privilegeNodes.stream()
            .map(item -> item.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID))
            .filter(Objects::nonNull)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
        if (permittedExternalIds.isEmpty()) {
            return SysResult.success(Collections.emptyList());
        }
        // 2. 附属全量列表（与分页版相同 SQL 条件，无 limit；再按架构权限过滤）
        DigitalHuman affiliateQuery = new DigitalHuman();
        affiliateQuery.setCode(param.getCode());
        affiliateQuery.setBusinessType(param.getBusinessType());
        affiliateQuery.setListShow(param.getListShow());
        List<DigitalHuman> affiliateRows = digitalHumanDao.getDigitalHumanAffiliateListByHumanCodeAll(affiliateQuery);
        if (!CollectionUtils.isEmpty(affiliateRows)) {
            affiliateRows.forEach(this::assembleFlowReplyUrl);
        }
        if (CollectionUtils.isEmpty(affiliateRows)) {
            return SysResult.success(Collections.emptyList());
        }
        // 3. 附属人 UniSphere 绑定（binding_type=2 每人至多一行）与 permittedExternalIds 求交
        List<Long> humanIds = affiliateRows.stream().map(DigitalHuman::getId).filter(Objects::nonNull).toList();
        Map<Long, HumanExternalBinding> uniBindingByHumanId =
            humanExternalBindingService.mapActiveUniSphereBindingByHumanIds(humanIds);
        List<HumanUniSphereExternalRow.AffHuman> filtered = new ArrayList<>();
        for (DigitalHuman row : affiliateRows) {
            Long hid = row.getId();
            if (hid == null) {
                continue;
            }
            HumanExternalBinding binding = uniBindingByHumanId.get(hid);
            if (binding == null || binding.getExternalId() == null
                || !permittedExternalIds.contains(binding.getExternalId())) {
                continue;
            }
            HumanUniSphereExternalRow.AffHuman vo = new HumanUniSphereExternalRow.AffHuman();
            BeanUtils.copyProperties(row, vo);
            vo.setUniSphereExternalId(binding.getExternalId());
            filtered.add(vo);
        }
        return SysResult.success(filtered);
    }

    /**
     * 14、前台：获取数字人头像集合
     *
     * @param boId boId
     * @return 数字人头像集合
     */
    @Override
    public SysResult<?> getPortalDigitalHumanFigureMap(Long boId) {
        logger.info("用户【{}】查询数字人头像集合", boId);
        HashMap<String, DigitalHuman> map = redisCache.getCacheObject(RedisConstants.getHumanFigureMapKey());
        if (null == map) {
            List<DigitalHuman> digitalHumanList = digitalHumanDao.getDigitalHumanFigureAll();
            map = new HashMap<>(digitalHumanList.size());
            for (DigitalHuman digitalHuman : digitalHumanList) {
                map.put(digitalHuman.getCode(), digitalHuman);
            }
            redisCache.setCacheObject(RedisConstants.getHumanFigureMapKey(), map, 7, TimeUnit.DAYS);

        }
        return SysResult.success(map);
    }
    /**
     * 15、前台：获取数字人头像集合 带系统id
     *
     * @param digitalHuman digitalHuman
     * @return 数字人列表
     */
    @Override
    public SysResult<?> getPortalDigitalHumanListBySystemId(DigitalHuman digitalHuman) {
        digitalHuman.setListShow(true);
        int count = digitalHumanDao.getDigitalHumanListBySystemIdCountTotal(digitalHuman);
        List<DigitalHuman> list = new ArrayList<>();
        if (count > 0) {
            list = digitalHumanDao.getDigitalHumanListBySystemId(digitalHuman);
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    /**
     * ------------------------------------前台结束-----------------------------------------
     * ------------------------------------核心会话开始--------------------------------------
     * 核心:会话获取数字人信息接口
     *
     * @param accountId accountId
     */
    @Override
    public DigitalHuman getDigitalHumanCacheByAccountId(Long accountId) {
        DigitalHuman human = redisCache.getCacheObject(RedisConstants.getHumanCacheAccountIdKey(accountId));
        if (null == human) {
            human = digitalHumanDao.getDigitalHumanByAccountId(accountId);
            if (null != human) {
                // 注意这里开通了再设置flowReplyUrl(有的地方直接根据这个地址判断是否支持流式回复)
                this.assembleFlowReplyUrl(human);
                redisCache.setCacheObject(RedisConstants.getHumanCacheAccountIdKey(accountId), human, 60, TimeUnit.DAYS);
                return human;
            }
            return null;
        }
        return human;
    }

    @Override
    public DigitalHuman getChannelDigitalHumanCacheByFeedbackId(String feedbackId) {
        try {
            String key = RedisConstants.getFeedbackIdKey(feedbackId);
            String cacheObject = redisCache.getCacheObject(key);
            log.info("[humanCode缓存-取]-{}-{}", key, cacheObject);
            if (null == cacheObject) {
                return null;
            }
           return getPortalDigitalHumanByCode(cacheObject.split("#")[0]);
        } catch (RuntimeException e) {
            logger.error("getChannelDigitalHumanCacheByFeedbackId() error, msg:【{}】", e.getMessage());
            return null;
        }
    }

    @Override
    public DigitalHuman getDigitalHumanCacheByBoId(String boId) {
        try {
            Object cacheObject = redisCache.getCacheObject(RedisConstants.BO_ID_DIGITAL_HUMAN + boId);
            if (null == cacheObject) {
                return null;
            }
            return JSONObject.parseObject(cacheObject.toString(), DigitalHuman.class);
        } catch (RuntimeException e) {
            logger.error("getDigitalHumanCacheByBoId() error, msg:【{}】", e.getMessage());
            return null;
        }
    }


    /**
     * 删除数字人code list cache
     */
    @Override
    public void delCacheOfHumanAllCode() {
        redisCache.deleteObject(RedisConstants.HUMAN_ALL_CODE_LIST);
        // 清除智农通allCodeList缓存
        zntServiceProperties.clearHumanAllCodeListCacheOfZnt();
    }



    /**
     * ------------------------------------核心会话结束---------------------------------------
     * 删除解绑公众号
     *
     * @param ids 数字人ids
     */
    private void unbindingAccountByIds(List<Long> ids) {
        for (Long id : ids) {
            DigitalHuman item = getHumanCache(id);
            if (!"0".equals(item.getAccountId().toString())) {
                bindingAccount(item.getAccountId(), item.getId(), false);
            }
        }
    }

    /**
     * 绑定/解绑公众号
     * tag=true 绑定 false 解绑
     *
     * @param accountId 公众号id
     * @param id        数字人id
     * @param tag       true/false
     */
    private void bindingAccount(Long accountId, Long id, boolean tag) {
        //1.操作公众号绑定
        Boolean re = zntServiceProperties.bindAccountChatBot(accountId.toString(), String.valueOf(tag));
        String d = tag ? "绑定" : "解绑";
        String s = re ? "成功" : "失败";
        logger.info("【数字人{}公众号{}】数字人id={},公众号id={}", d, s, id, accountId);
        //2.处理缓存
        setHumanCacheByAccountId(accountId, tag);
    }

    /**
     * 设置数字人详情缓存
     *
     * @param accountId 公众号id
     * @param tag       true-更新缓存 false-删除缓存
     */
    private void setHumanCacheByAccountId(Long accountId, boolean tag) {
        if (tag) {
            //创建缓存--注已排除公众号id = 0 的状态
            DigitalHuman human = digitalHumanDao.getDigitalHumanByAccountId(accountId);
            if (null != human) {
                this.assembleFlowReplyUrl(human);
                redisCache.setCacheObject(RedisConstants.getHumanCacheAccountIdKey(accountId), human, 60, TimeUnit.DAYS);
            }
        } else {
            //删除缓存
            redisCache.deleteObject(RedisConstants.getHumanCacheAccountIdKey(accountId));
        }
    }
    public void deleteHumanCache(Long id) {
        redisCache.deleteObject(getHumanCacheKey(id));
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(id);
        if (digitalHuman != null){
            redisCache.deleteObject(RedisConstants.HUMAN_CODE_CACHE + digitalHuman.getCode());
            redisCache.deleteObject(RedisConstants.getHumanCacheAccountIdKey(digitalHuman.getAccountId()));
            deleteHumanAccountIdBriefListCache(digitalHuman.getAccountId());
        }
        logger.info("【数字人缓存】删除成功，id={},human={}", id, digitalHuman);
    }

    @Override
    public List<DigitalHumanAccountBriefVo> listPortalDigitalHumanBriefByAccountIdFromCacheOrDb(Long accountId) {
        if (accountId == null || accountId <= 0) {
            return Collections.emptyList();
        }
        String cacheKey = RedisConstants.getHumanCacheAccountIdBriefListKey(accountId);
        List<DigitalHumanAccountBriefVo> cached = redisCache.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        List<DigitalHuman> rows = digitalHumanDao.selectListByAccountId(accountId);
        List<DigitalHumanAccountBriefVo> result = DigitalHumanAccountBriefVo.fromList(rows);
        redisCache.setCacheObject(cacheKey, result,
                RedisExpireConstants.DIGITAL_HUMAN_BRIEF_BY_ACCOUNT_ID_CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        return result;
    }

    private void deleteHumanAccountIdBriefListCache(Long accountId) {
        if (accountId != null && accountId > 0) {
            redisCache.deleteObject(RedisConstants.getHumanCacheAccountIdBriefListKey(accountId));
        }
    }

    private void assembleFlowReplyUrl(DigitalHuman digitalHuman) {
        // 注意这里开通了再设置flowReplyUrl(有的地方直接根据这个地址判断是否支持流式回复)
        Boolean flowReply = digitalHuman.getFlowReply();
        if (flowReply != null && flowReply){
            digitalHuman.setFlowReplyUrl(flowReplyUrl);
        }
    }

    private void deleteHumanCacheKeys(List<Long> ids) {
        redisCache.deleteObject(getHumanCacheKeys(ids));
    }

    private String getHumanCacheKey(Long id) {
        return RedisConstants.HUMAN_CACHE + id;
    }

    private List<String> getHumanCacheKeys(List<Long> ids) {
        List<String> keys = new ArrayList<>(ids.size());
        for (Long id : ids) {
            keys.add(getHumanCacheKey(id));
        }
        return keys;
    }
    /**
     * 获取数字人codeList
     *
     * @return list
     */
    private List<Object> getAllCodeListWithCache() {
        List<Object> cacheList = redisCache.getCacheList(RedisConstants.HUMAN_ALL_CODE_LIST);
        if (!CollectionUtils.isEmpty(cacheList)) {
            return cacheList;
        }
        List<String> codeList = digitalHumanDao.selectAllCodeList();
        redisCache.setCacheList(RedisConstants.HUMAN_ALL_CODE_LIST, codeList);
        return cacheList;
    }


    /**
     * 返回有权限的菜单
     *
     * @param pageList     pageList
     * @param digitalHuman digitalHuman
     * @return 有权限的菜单
     */
    private List<DigitalHuman> filterPermissionMenu(List<DigitalHuman> pageList, DigitalHuman digitalHuman, Long enterpriseId) {
        List<String> codeList = pageList.stream().map(DigitalHuman::getCode).toList();
        long userId = Long.parseLong(digitalHuman.getParams().get("userId").toString());
        Map<String, MenuPermissionDTO> menuPermissionDTOMap = qlwApiService.getAuthorizedMenuCodeMap(userId, enterpriseId, codeList);
        if (CollectionUtils.isEmpty(menuPermissionDTOMap)){
            return new ArrayList<>();
        }
        List<DigitalHuman> allResultList = new ArrayList<>();
        for (DigitalHuman human : pageList) {
            MenuPermissionDTO menuPermissionDTO = menuPermissionDTOMap.get(human.getCode());
            if (menuPermissionDTO != null) {
                allResultList.add(human);
            }
        }
        return allResultList;
    }


    /**
     * 获取accountId:humanCode map
     * @return map
     */
    private Map<String, String> getAccountHumanCodeMap() {
        String cacheKey = RedisConstants.PUBLIC_ACCOUNT_HUMAN_CODE_HASH;
        Map<String, String> cacheMap = redisCache.getCacheMap(RedisConstants.PUBLIC_ACCOUNT_HUMAN_CODE_HASH);
        if (!CollectionUtils.isEmpty(cacheMap)) {
            return cacheMap;
        }
        List<DigitalHuman> digitalHumanList = digitalHumanDao.selectAccountAndHumanCode();
        if (CollectionUtils.isEmpty(digitalHumanList)) {
            return new HashMap<>();
        }
        Map<String, String> collect = digitalHumanList.stream().collect(Collectors.toMap(item -> item.getAccountId().toString(), DigitalHuman::getCode, (v1, v2) -> v1));
        redisCache.setCacheMap(cacheKey, collect);
        return collect;
    }

    /**
     * 删除accountId humanCode map cache
     */
    private void deleteAccountAndHumanCodeMapCache(){
        redisCache.deleteObject(RedisConstants.PUBLIC_ACCOUNT_HUMAN_CODE_HASH);
    }

    public void deleteHumanFigureMapCache(){
        //头像缓存
        redisCache.deleteObject(RedisConstants.getHumanFigureMapKey());
    }

    /**
     * 获取voiceCode
     * @param voice
     * @return
     */
    private String getVoiceCode(Integer voice) {
        if (null == voice) {
            return "";
        }
        SysDictData param = new SysDictData();
        param.setDictLabel(voice.toString());
        param.setDictType("human_voice_options");
        SysDictData data = sysDictDataDao.selectEntity(param);
        if (null == data) {
            logger.warn("获取voiceCode为空,label:【{}】", voice);
            return "";
        }
        String dictValue = data.getDictValue();
        // 微软
        if (StringUtils.isNotBlank(dictValue) && dictValue.startsWith("zh-CN-")) {
            return dictValue;
        }
        return "";
    }


    /**
     * 填充颜色属性
     * @param digitalHuman
     */
    private  void  assemblePortalAppearance(DigitalHuman digitalHuman){
        if (null == digitalHuman){
            return;
        }
        List<HumanAppearance> humanAppearances = humanAppearanceDao.selectSelectedSimpleByHumanId(digitalHuman.getId());
        if (!CollectionUtils.isEmpty(humanAppearances)) {
            for (HumanAppearance humanAppearance : humanAppearances) {
                Integer clientType = humanAppearance.getClientType();
                if (null == clientType) {
                    continue;
                }
                if (clientType == 1) {
                    digitalHuman.setWebAppearance(humanAppearance);
                } else if (clientType == 2) {
                    digitalHuman.setAppAppearance(humanAppearance);
                }
            }
        }
        // web
        HumanAppearance webAppearance = digitalHuman.getWebAppearance();
        // 默认颜色
        if (null == webAppearance){
            webAppearance = new HumanAppearance();
            webAppearance.setClientType(1);
            webAppearance.setImageType(digitalHuman.getImageType());
        }
        handleDefaultValue(webAppearance);
        adaptColor(webAppearance);
        digitalHuman.setWebAppearance(webAppearance);
        // app
        HumanAppearance appAppearance = digitalHuman.getAppAppearance();
        if (null == appAppearance){
            appAppearance = new HumanAppearance();
            appAppearance.setImageType(digitalHuman.getImageType());
            appAppearance.setClientType(2);
        }
        handleDefaultValue(appAppearance);
        adaptColor(appAppearance);
        digitalHuman.setAppAppearance(appAppearance);
    }

    private static void adaptColor(HumanAppearance webAppearance) {
        webAppearance.setCommon_question_background(webAppearance.getCommonQuestionBackground());
        webAppearance.setCommon_question_border(webAppearance.getCommonQuestionBorder());
    }


    /**
     * 处理默认值
      * @param webAppearance
     */
    private static void handleDefaultValue(HumanAppearance webAppearance) {
        String commonQuestionBorder = webAppearance.getCommonQuestionBorder();
        if (StringUtils.isBlank(commonQuestionBorder)){
            webAppearance.setCommonQuestionBorder("rgba(0, 0, 0, 1)");
        }
        String commonQuestionBackground = webAppearance.getCommonQuestionBackground();
        if (StringUtils.isBlank(commonQuestionBackground)){
            webAppearance.setCommonQuestionBackground("rgba(250, 250, 250, 1)");
        }
        String theme = webAppearance.getTheme();
        if (StringUtils.isBlank(theme)){
            webAppearance.setTheme("rgba(250, 250, 250, 1)");
        }
        String questionBackgroundColor = webAppearance.getQuestionBackgroundColor();
        if (StringUtils.isBlank(questionBackgroundColor)){
            webAppearance.setQuestionBackgroundColor("rgba(246, 247, 248, 1)");
        }
        String questionFontsColor = webAppearance.getQuestionFontsColor();
        if (StringUtils.isBlank(questionFontsColor)){
            webAppearance.setQuestionFontsColor("rgba(0, 0, 0, 1)");
        }
        String replyBackgroundColor = webAppearance.getReplyBackgroundColor();
        if (StringUtils.isBlank(replyBackgroundColor)){
            webAppearance.setReplyBackgroundColor("rgba(246, 247, 248, 1)");
        }
        String replyFontsColor = webAppearance.getReplyFontsColor();
        if (StringUtils.isBlank(replyFontsColor)){
            webAppearance.setReplyFontsColor("rgba(0, 0, 0, 1)");
        }
    }


    /**
     * 处理语音详情
     * @param digitalHuman
     */
    private void handleVoiceDetail(DigitalHuman digitalHuman) {
        if (null == digitalHuman || digitalHuman.getVoice() == null) {
            return;
        }
        VoiceConfig voiceConfig = voiceCofigDao.selectByPrimaryKey(Long.parseLong(digitalHuman.getVoice().toString()));
        if (null == voiceConfig) {
            log.warn("获取voiceConfig为空,id:【{}】，humanId:【{}】", digitalHuman.getVoice(), digitalHuman.getId());
            return;
        }
        Integer voiceType = voiceConfig.getVoiceType();
        AppConfig appConfig = JSONObject.parseObject(voiceConfig.getAppConfig(), AppConfig.class);
        Integer voiceId = appConfig.getVoiceId();
        digitalHuman.setVoiceType(voiceConfig.getVoiceType());
        digitalHuman.setAppVoiceConfig(appConfig);
        if (Objects.equals(voiceType, VoiceTypeEnum.BaiDu.getTypeId())) {
            digitalHuman.setVoiceCode("");
            digitalHuman.setVoice(voiceId);
        } else if (Objects.equals(voiceType, VoiceTypeEnum.MS.getTypeId())) {
            digitalHuman.setVoiceCode(appConfig.getVoiceCode());
            digitalHuman.setVoice(voiceId);
        }
    }

    private void assembleVoiceParam(Long voiceId, DigitalHuman exist, DigitalHuman updateHuman) {
        VoiceConfig voiceConfig = voiceCofigDao.selectByPrimaryKey(voiceId);
        if (null == voiceConfig){
            log.warn("通过id查询语音不存在，id:【{}】", voiceId);
            throw new RuntimeException("语音不存在");
        }
        // 处理voice参数
        if (exist.getVoice() != Integer.parseInt(String.valueOf(voiceId))) {
            updateHuman.setVoice(Math.toIntExact(voiceConfig.getId()));
            AppConfig appConfig = JSONObject.parseObject(voiceConfig.getAppConfig(), AppConfig.class);
            Integer voiceType = voiceConfig.getVoiceType();
            if (Objects.equals(voiceType, VoiceTypeEnum.BaiDu.getTypeId()) || Objects.equals(voiceType, VoiceTypeEnum.AiLiYun.getTypeId())) {
                updateHuman.setVoiceCode("");
            } else if (Objects.equals(voiceType, VoiceTypeEnum.MS.getTypeId())) {
                updateHuman.setVoiceCode(appConfig.getVoiceCode());
            }

        }
    }
    
    /**
     * 根据 code 获取数字人详情（支持多语言）
     *
     * @param code 数字人code
     * @param languageCode 语言代码（zh, en, es, pt等）
     * @return 数字人详情
     */
    public DigitalHuman getPortalDigitalHumanByCode(String code, String languageCode) {
        // 1. 获取基础数字人信息
        DigitalHuman human = getPortalDigitalHumanByCode(code);
        if (human == null) {
            return null;
        }
        
        // 2. 标准化语言代码
        String normalizedLang = LanguageUtils.normalizeLanguageCode(languageCode);
        
        // 3. 加载多语言数据
        loadI18nData(human, normalizedLang);

        // 4. 绑定通道基础信息（默认通道优先）
        human.setChannels(digitalHumanChannelService.listPortalByHumanId(human.getId()));
        
        return human;
    }
    
    /**
     * 加载多语言数据并设置到数字人对象
     * 
     * 语言匹配优先级规则：
     * 1. 精确匹配：优先匹配完整的语言代码（如：zh-TW）
     * 2. 主语言匹配：如果精确匹配失败，降级匹配主语言代码（如：zh）
     * 3. 基础信息：如果都匹配不到，使用基础信息中的字段值
     * 
     * 示例：
     * - 请求 zh-TW → 优先匹配 zh-TW → 匹配不到则匹配 zh → 都匹配不到则使用基础信息
     * - 请求 zh-CN → 优先匹配 zh-CN → 匹配不到则匹配 zh → 都匹配不到则使用基础信息
     * - 请求 zh → 匹配 zh → 匹配不到则使用基础信息
     */
    private void loadI18nData(DigitalHuman human, String languageCode) {
        // 1. 获取语言降级匹配列表（如：zh-TW -> [zh-TW, zh]）
        List<String> fallbackList = LanguageUtils.getLanguageFallbackList(languageCode);
        
        DigitalHumanI18n i18n = null;
        
        // 2. 按优先级尝试匹配
        for (String lang : fallbackList) {
            // 优先从缓存获取
            String cacheKey = RedisConstants.HUMAN_I18N_CACHE + human.getId() + ":" + lang;
            i18n = redisCache.getCacheObject(cacheKey);
            
            if (i18n != null) {
                break;
            }
            
            // 从数据库查询
            i18n = digitalHumanI18nDao.selectByHumanIdAndLanguage(human.getId(), lang);
            if (i18n != null) {
                // 缓存查询结果
                redisCache.setCacheObject(cacheKey, i18n, 30, TimeUnit.MINUTES);
                break;
            }
            
            // 缓存null结果，避免重复查询
            redisCache.setCacheObject(cacheKey, null, 30, TimeUnit.MINUTES);
        }
        
        // 3. 如果匹配到多语言数据，使用多语言数据替换基础信息对应字段
        if (i18n != null) {
            if (StringUtils.isNotBlank(i18n.getName())) {
                human.setName(i18n.getName());
            }
            if (StringUtils.isNotBlank(i18n.getGreetings())) {
                human.setGreetings(i18n.getGreetings());
            }
            if (StringUtils.isNotBlank(i18n.getSummary())) {
                human.setSummary(i18n.getSummary());
            }
        }
        // 4. 如果匹配不到，基础信息字段值保持不变（已经是基础信息的值）
        
        // 5. 记录当前语言
        human.setCurrentLanguage(languageCode);
    }
    
    /**
     * 清除数字人多语言缓存
     *
     * @param humanId 数字人ID
     */
    public void clearHumanI18nCache(Long humanId) {
        // 清除该数字人的所有语言缓存
        // 由于RedisCache没有通配符删除方法，这里清除基础缓存，让下次查询时重新加载
        DigitalHuman human = digitalHumanDao.selectByPrimaryKey(humanId);
        if (human != null && StringUtils.isNotBlank(human.getCode())) {
            String baseCacheKey = RedisConstants.HUMAN_CODE_CACHE + human.getCode();
            redisCache.deleteObject(baseCacheKey);
        }
    }
}
