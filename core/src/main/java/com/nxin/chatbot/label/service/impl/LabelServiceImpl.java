package com.nxin.chatbot.label.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.LabelConstants;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.label.dao.LabelCategoryDao;
import com.nxin.chatbot.label.dao.LabelFeedbackDao;
import com.nxin.chatbot.label.dao.UserFeedbackDao;
import com.nxin.chatbot.label.domain.LabelCategory;
import com.nxin.chatbot.label.domain.LabelFeedback;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.label.service.LabelService;
import com.nxin.chatbot.label.vo.CategoryDetailVo;
import com.nxin.chatbot.label.vo.CategoryParamDetailVo;
import com.nxin.chatbot.label.vo.FeedbackParamDetailVo;
import com.nxin.chatbot.label.vo.LabelDetailVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 反馈标签服务
 *
 * @author slj
 * @date 2023/08/10 14:17
 **/
@Service
@Slf4j
public class LabelServiceImpl implements LabelService {

    /**
     * 每组类别固定个数
     */
    private static final int DEFAULT_EACH_GROUP_CATEGORY_SIZE = 4;

    @Resource
    private LabelCategoryDao labelCategoryDao;
    @Resource
    private LabelFeedbackDao labelFeedbackDao;
    @Resource
    private UserFeedbackDao userFeedbackDao;
    @Resource
    private RedisService redisService;
    @Resource
    private DigitalHumanService digitalHumanService;


    @Override
    public SysResult<?> selectAllWithFill(String systemId) {
        if (StringUtils.isBlank(systemId)) {
            systemId = Constants.DEFAULT_SYSTEM_ID;
        }
        List<CategoryDetailVo> labelDetailVos = labelCategoryDao.selectAllEffectiveCategory(systemId);
        if (CollectionUtils.isEmpty(labelDetailVos)) {
            log.warn("通过systemId:【{}】查询的类别为空！", systemId);
            return SysResult.success(new ArrayList<>());
        }
        //  map(id:detailVo)
        Map<Long, CategoryDetailVo> labelDetailVoMap = labelDetailVos.stream().collect(
                Collectors.toMap(CategoryDetailVo::getCategoryId, Function.identity(), (key1, key2) -> key1));
        // 非parent集合(二级所有集合)
        List<CategoryDetailVo> childrenList = new ArrayList<>();
        for (CategoryDetailVo labelDetailVo : labelDetailVos) {
            if (labelDetailVo.getParentId() != 0){
                childrenList.add(labelDetailVo);
            }
        }
        if (CollectionUtils.isEmpty(childrenList)) {
            return SysResult.success(new ArrayList<>());
        }
        for (CategoryDetailVo labelDetailVo : childrenList) {
            Long parentId = labelDetailVo.getParentId();
            CategoryDetailVo parentVo = labelDetailVoMap.get(parentId);
            labelDetailVo.setFirstCategoryName(parentVo.getName());
            labelDetailVo.setFirstCategoryId(parentVo.getCategoryId());
        }
        // 根据parent分组
        Map<Long, List<CategoryDetailVo>> groups = childrenList.stream().collect(
                Collectors.groupingBy(CategoryDetailVo::getParentId));
        for (Long parentId : groups.keySet()) {
            List<CategoryDetailVo> voList = groups.get(parentId);
            // 不够填充
            if (voList.size() < DEFAULT_EACH_GROUP_CATEGORY_SIZE) {
                CategoryDetailVo parentVo = labelDetailVoMap.get(parentId);
                if (null == parentVo) {
                    log.warn("通过parenId:【{}】查询的vo为空", parentId);
                    continue;
                }
                for (int i = 0; i < DEFAULT_EACH_GROUP_CATEGORY_SIZE - voList.size() - 1; i++) {
                    CategoryDetailVo labelDetailVo = new CategoryDetailVo();
                    labelDetailVo.setParentId(parentId);
                    labelDetailVo.setFirstCategoryName(parentVo.getName());
                    labelDetailVo.setFirstCategoryId(parentVo.getCategoryId());
                    labelDetailVo.setName("");
                    childrenList.add(labelDetailVo);
                }
            }
        }
        return SysResult.success(groups);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateAll(CategoryParamDetailVo labelParamDetailVo, Long userId) {
        String systemId = labelParamDetailVo.getSystemId();
        if (StringUtils.isBlank(systemId)) {
            return SysResult.fail("系统Id为空！");
        }
        List<CategoryDetailVo> activeList = labelParamDetailVo.getActiveList();
        List<CategoryDetailVo> passiveList = labelParamDetailVo.getPassiveList();
        handleCategoryUpdate(activeList, systemId, userId, LabelConstants.ACTIVE_LABEL_PARENT_ID) ;
        handleCategoryUpdate(passiveList, systemId, userId, LabelConstants.PASSIVE_LABEL_PARENT_ID);
        redisService.remove(RedisConstants.LABEL_BY_FIRST_CATEGORY_ID + activeList.get(0).getFirstCategoryId());
        redisService.remove(RedisConstants.LABEL_BY_FIRST_CATEGORY_ID + passiveList.get(0).getFirstCategoryId());
        return SysResult.success();
    }

    @Override
    public SysResult<?> findSecondCategoryByParentId(Long parentId){
        return SysResult.success(labelCategoryDao.findSecondCategoryByParentId(parentId));

    }

    @Override
    public SysResult<?> insertFeedback(LabelFeedback labelFeedback, Long userId) {
        String name = labelFeedback.getName();
        if (StringUtils.isBlank(name) || name.length() > 20) {
            log.warn("标签名称为空，或者长度大于20，name:【{}】", name);
            return SysResult.fail("标签名称长度为1到20字！");
        }
        Long categoryId = labelFeedback.getCategoryId();
        if (null == categoryId) {
            return SysResult.fail("反馈类别不能为空！");
        }
        LabelCategory labelCategory = labelCategoryDao.selectByPrimaryKey(categoryId);
        if (labelCategory == null){
            log.warn("反馈对应的类别:【{}】不存在！",categoryId);
            return SysResult.fail("反馈对应的类别不存在！");
        }
        // 校验该类别下是否已经存在
        LabelFeedback selectLabel = labelFeedbackDao.selectByNameAndCategoryId(name.trim(), categoryId);
        if (selectLabel != null) {
            log.warn("该类别:【{}】下已经存在该标签：【{}】", categoryId, name);
            return SysResult.fail("该类别下已经存在该标签!");
        }
        labelFeedback.setCreateBy(userId);
        labelFeedback.setUpdateBy(userId);
        labelFeedbackDao.insertSelective(labelFeedback);
        redisService.remove(RedisConstants.LABEL_BY_FIRST_CATEGORY_ID  + labelCategory.getParentId());
        redisService.remove(RedisConstants.LABEL_INFO_BY_ID + labelFeedback.getLabelId());
        return SysResult.success();
    }

    @Override
    public SysResult<?> findLabelList(String systemId, LabelDetailVo labelDetailVo) {
        return SysResult.success(labelFeedbackDao.findList(systemId, labelDetailVo));
    }

    @Override
    public LabelDetailVo findLabelInfo(String systemId, Long labelId) {
        return labelFeedbackDao.findLabelInfo(systemId, labelId);
    }

    @Override
    public SysResult<?> updateFeedback(LabelFeedback labelFeedback, Long userId) {
        String name = labelFeedback.getName();
        if (StringUtils.isBlank(name) || name.length() > 20) {
            log.warn("标签名称为空，或者长度大于20，name:【{}】", name);
            return SysResult.fail("标签名称长度为1到20字！");
        }
        Long categoryId = labelFeedback.getCategoryId();
        if (null == categoryId) {
            return SysResult.fail("反馈类别不能为空！");
        }
        LabelCategory labelCategory = labelCategoryDao.selectByPrimaryKey(categoryId);
        if (labelCategory == null){
            log.warn("反馈对应的类别:【{}】不存在！",categoryId);
            return SysResult.fail("反馈对应的类别不存在！");
        }
        Long labelId = labelFeedback.getLabelId();
        if (null == labelId) {
            return SysResult.fail("标签id为空");
        }
        labelFeedback.setUpdateBy(userId);
        labelFeedback.setUpdateTime(new Date());
        labelFeedbackDao.updateByPrimaryKeySelective(labelFeedback);
        redisService.remove(RedisConstants.LABEL_BY_FIRST_CATEGORY_ID  + labelCategory.getParentId());
        redisService.remove(RedisConstants.LABEL_INFO_BY_ID + labelId);
        return SysResult.success();
    }

    @Override
    public SysResult<?> findUserFeedbackPageList(Long userId, UserFeedback userFeedback) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", Collections.emptyList());
        int totalAmount = userFeedbackDao.findTotalAmount(userFeedback);
        if (totalAmount == 0) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", totalAmount);
        resultObj.put("list", userFeedbackDao.findUserFeedbackPageList(userFeedback));
        return SysResult.success(resultObj);
    }

    @Override
    public SysResult<?> findPortalCategoryListByType(Long categoryId, String systemId) {
        String key = RedisConstants.LABEL_BY_FIRST_CATEGORY_ID + categoryId;
        List<Object> listCache = redisService.listGet(key, 0, -1);
        if (!CollectionUtils.isEmpty(listCache)) {
            return SysResult.success(listCache);
        }
        LabelDetailVo labelDetailVo = new LabelDetailVo();
        labelDetailVo.setFirstCategoryId(categoryId);
        List<LabelDetailVo> list = labelFeedbackDao.findList(systemId, labelDetailVo);
        if (CollectionUtils.isEmpty(list)) {
            log.warn("通过parentId：【{}】查询的类别为空！", categoryId);
            throw new RuntimeException("查询的类别为空!");
        }
        Map<String, List<LabelDetailVo>> collect = list.stream().collect(Collectors.groupingBy(LabelDetailVo::getSecondCategoryName));
        JSONArray jsonArray = new JSONArray();
        for (Map.Entry<String, List<LabelDetailVo>> entry : collect.entrySet()) {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("name", entry.getKey());
            jsonObject.put("list", entry.getValue());
            jsonArray.add(jsonObject);
        }
        redisService.remove(key);
        for (Object o : jsonArray) {
            redisService.listAdd(key, o);
        }
        return SysResult.success(jsonArray);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addUserFeedback(FeedbackParamDetailVo vo){
        String otherFeedback = vo.getOtherFeedback();
        String selectLabelIds = vo.getSelectLabelIds();
        if (StringUtils.isBlank(selectLabelIds) && StringUtils.isBlank(otherFeedback)) {
            log.warn("反馈内容为空！userId:【{}】", vo.getCreateBy());
            return SysResult.fail("反馈内容为空！");
        }
        Long firstCategoryId = vo.getFirstCategoryId();
        if (null == firstCategoryId) {
            return SysResult.fail("分类id为空！");
        }
        Long humanId = vo.getHumanId();
        if (null == humanId){
            return SysResult.fail("数字人id为空！");
        }
        if (StringUtils.isBlank(vo.getQuestionContent()) || StringUtils.isBlank(vo.getAnswerContent())){
            return SysResult.fail("问题和答案不能为空！");
        }
        DigitalHuman humanCache = digitalHumanService.getHumanCache(humanId);
        if (null == humanCache){
            log.warn("没有编号：【{}】的数字人！", humanId);
            return SysResult.fail("没有找到该数字人的");
        }
        ArrayList<UserFeedback> userFeedbackArrayList = new ArrayList<>();
        if (StringUtils.isNotBlank(otherFeedback)) {
            if (otherFeedback.length() > 500){
                return SysResult.fail("填写的内容不能大与500字！");
            }
            UserFeedback userFeedback = vo.selectivePackageUserFeedback(humanCache, otherFeedback, vo);
            userFeedbackArrayList.add(userFeedback);
        }
        if (StringUtils.isNotBlank(selectLabelIds)){
            String[] split = selectLabelIds.split(",");
            List<LabelDetailVo> voList = multiGetLabelInfo(split);
            if (!CollectionUtils.isEmpty(voList)){
                for (LabelDetailVo labelDetailVo : voList) {
                    UserFeedback userFeedback = vo.selectivePackageUserFeedback(humanCache, labelDetailVo, vo);
                    userFeedbackArrayList.add(userFeedback);
                }
            }
        }
        userFeedbackDao.batchInsert(userFeedbackArrayList);
        return SysResult.success();
    }


    /**
     * 处理更新
     */
    private void handleCategoryUpdate(List<CategoryDetailVo> list, String systemId, Long userId, long parentId) {
        if (CollectionUtils.isEmpty(list)) {
            log.warn("类别为空，userId:【{}】", userId);
            throw new RuntimeException("类别为空！");
        }
        ArrayList<Long> deleteIds = new ArrayList<>();
        for (CategoryDetailVo labelDetailVo : list) {
            String name = labelDetailVo.getName();
            if (StringUtils.isBlank(name)) {
                Long categoryId = labelDetailVo.getCategoryId();
                if (null == categoryId){
                    continue;
                }
                deleteIds.add(labelDetailVo.getCategoryId());
                continue;
            }
            labelDetailVo.setName(name);
            String detailVoSystemId = labelDetailVo.getSystemId();
            if (StringUtils.isBlank(detailVoSystemId)) {
                labelDetailVo.setSystemId(systemId);
            }
            Long createBy = labelDetailVo.getCreateBy();
            if (null == createBy) {
                labelDetailVo.setCreateBy(userId);
            }
            labelDetailVo.setParentId(parentId);
            labelDetailVo.setUpdateBy(userId);
            labelCategoryDao.insertOrUpdate(labelDetailVo);
        }
        if (!CollectionUtils.isEmpty(deleteIds)) {
            labelCategoryDao.batchInvalidByIdList(deleteIds);
        }
    }

    /**
     * 批量获取label详情
     * @param labelIdArr
     * @return
     */
    private List<LabelDetailVo> multiGetLabelInfo(String[] labelIdArr) {
        if (null == labelIdArr || labelIdArr.length == 0) {
            return new ArrayList<>();
        }
        ArrayList<String> keyList = new ArrayList<>();
        for (String s : labelIdArr) {
            keyList.add(RedisConstants.LABEL_INFO_BY_ID + s);
        }
        List<Object> list = redisService.multiGet(keyList);
        ArrayList<LabelDetailVo> resultList = new ArrayList<>();
        if (!CollectionUtils.isEmpty(list)) {
            for (Object o : list) {
                if (null == o){
                    continue;
                }
                LabelDetailVo labelDetailVo = JSONObject.parseObject(JSONObject.toJSONString(o), LabelDetailVo.class);
                resultList.add(labelDetailVo);
            }
        }
        // 查询缓存中没有的数据
        if (resultList.size() < labelIdArr.length) {
            List<String> noCacheLabelIdList = Arrays.stream(labelIdArr).filter(
                    firstItem -> resultList.stream().noneMatch(
                            resultItem -> resultItem.getLabelId().equals(Long.valueOf(firstItem)))).toList();
            List<Long> collect = noCacheLabelIdList.stream().map(Long::valueOf).toList();
            Map<Long, LabelDetailVo> mapByLabelIdList = labelFeedbackDao.findMapByLabelIdList(collect);
            if (!CollectionUtils.isEmpty(mapByLabelIdList)) {
                for (Map.Entry<Long, LabelDetailVo> longLabelDetailVoEntry : mapByLabelIdList.entrySet()) {
                    redisService.set(RedisConstants.LABEL_INFO_BY_ID + longLabelDetailVoEntry.getKey(), longLabelDetailVoEntry.getValue());
                    resultList.add(longLabelDetailVoEntry.getValue());
                }
            }
        }
        return resultList;
    }


}
