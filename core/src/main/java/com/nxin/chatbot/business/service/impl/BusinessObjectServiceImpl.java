package com.nxin.chatbot.business.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.business.dao.BusinessObjectDao;
import com.nxin.chatbot.business.dao.ObjectCommandDao;
import com.nxin.chatbot.business.domain.BusinessObject;
import com.nxin.chatbot.business.domain.ObjectCommand;
import com.nxin.chatbot.business.domain.param.BusinessObjectParam;
import com.nxin.chatbot.business.domain.param.ObjectCommandParam;
import com.nxin.chatbot.business.service.BusinessObjectService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.dao.CommandDao;
import com.nxin.chatbot.digital.domain.Command;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;


/**
 * 服务
 *
 * @author slj
 * @date 2023/08/09 10:44
 **/
@Service
@Slf4j
public class BusinessObjectServiceImpl implements BusinessObjectService {

    private static final Logger logger = LoggerFactory.getLogger(BusinessObjectServiceImpl.class);

    @Resource
    private BusinessObjectDao businessObjectDao;
    @Resource
    private CommandDao commandDao;
    @Resource
    private ObjectCommandDao objectCommandDao;
    /**
     * 分页查询
     * @param businessObjectParam
     * @return
     */
    @Override
    public SysResult<?> getBusinessObjectList(BusinessObjectParam businessObjectParam) {
        int count = businessObjectDao.getBusinessObjectListCountTotal(businessObjectParam);
        List<BusinessObject> list = new ArrayList<>();
        if (count > 0) {
            list = businessObjectDao.getBusinessObjectList(businessObjectParam);
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }

    /**
     * 2、管理：新增接口
     *
     * @param businessObject 参数
     * @return 成功/失败
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> addBusinessObject(BusinessObjectParam businessObject) {
        Long boId = Long.parseLong(businessObject.getParams().get("userId").toString());
        String userName = (String) businessObject.getParams().get("userName");
        // 1.参数校验
        if (StringUtils.isBlank(businessObject.getObjectId())
                || null == businessObject.getObjectType()) {
            return SysResult.fail("参数不正确：objectId objectType  等参数不能为空");
        }
        // 重复校验
        BusinessObjectParam selectParam = new BusinessObjectParam();
        selectParam.setObjectId(businessObject.getObjectId());
        selectParam.setObjectType(businessObject.getObjectType());
        int count = businessObjectDao.selectCount(selectParam);
        if (count > 0) {
            log.warn("objectId:{}，objectType:{}，已存在", businessObject.getObjectId(), businessObject.getObjectType());
            return SysResult.fail("该业务类型对象已存在");
        }
        businessObject.setCreateBy(boId);
        businessObject.setUpdateBy(boId);
        businessObject.setCreateName(userName);
        businessObject.setUpdateName(userName);
        int num = businessObjectDao.insertSelective(businessObject);
        if (num == 1) {
            return SysResult.success("新增成功");
        }
        return SysResult.fail("新增失败");
    }

    /**
     * 3、管理：编辑接口
     *
     * @param businessObject 参数
     * @return 成功/失败
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> updateBusinessObject(BusinessObjectParam businessObject) {
        Long boId = Long.parseLong(businessObject.getParams().get("userId").toString());
        String userName = (String) businessObject.getParams().get("userName");
        //1.参数校验
        Long id = businessObject.getId();
        if (null == id) {
            return SysResult.fail("参数不正确：id不能为空");
        }
        //2.1 校验
        BusinessObject exist = businessObjectDao.selectByPrimaryKey(id);
        if (null == exist) {
            return SysResult.fail("不存在不能修改");
        }
        //3.补充参数
        businessObject.setUpdateBy(boId);
        businessObject.setUpdateName(userName);
        businessObject.setUpdateTime(new Date());
        //4.0 修改
        int num = businessObjectDao.updateByPrimaryKeySelective(businessObject);
        if (num >= 0) {
            LoggerFactory.getLogger("business").info("用户：{}，修改：{}", boId, businessObject);
            return SysResult.success("修改成功");
        }
        return SysResult.fail("修改失败");
    }

    /**
     * 4、管理：删除接口
     *
     * @param ids      id
     * @param boId     用户id
     * @param userName userName
     * @return 删除信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysResult<?> deleteBusinessObject(List<Long> ids, Long boId, String userName) {
        //2.1 删除
        int count = businessObjectDao.deleteByIds(ids, boId, userName);
        if (count >= 0) {
            LoggerFactory.getLogger("business").info("用户：{}，删除：{}", boId, ids);
            //2.2 删除缓存
            return SysResult.success("删除成功");
        }
        return SysResult.fail("删除失败");
    }


    @Override
    public BusinessObject getBusinessObjectInfo(Long id) {
       BusinessObject human = businessObjectDao.selectByPrimaryKey(id);
        return human;
    }


    @Override
    public SysResult<?> addBusinessCommand(ObjectCommandParam param, Long userId, String userName) {
        Long businessId = param.getBusinessId();
        BusinessObject businessObject = businessObjectDao.selectByPrimaryKey(businessId);
        if (null == businessObject) {
            logger.warn("businessId:{}，业务对象不存在", businessId);
            return SysResult.fail("业务对象不存在");
        }
        String summary = param.getSummary();
        if (StringUtils.isBlank(summary)) {
            logger.warn("summary:{}，摘要不能为空", summary);
            return SysResult.fail("摘要不能为空");
        }
        Command addCommand = new Command();
        addCommand.setSummary(summary);
        addCommand.setName(param.getName());
        addCommand.setIconUrl(param.getIconUrl());
        addCommand.setGroupId(33L);
        addCommand.setCommandType(3);
        // 写死的
        addCommand.setCreateBy(userId);
        addCommand.setCreateName(userName);
        addCommand.setUpdateBy(userId);
        addCommand.setUpdateName(userName);
        commandDao.insertSelective(addCommand);
        Long id = addCommand.getId();
        // 绑定问题
        ObjectCommand addObjectCommand = new ObjectCommand();
        addObjectCommand.setBusinessId(businessId);
        addObjectCommand.setCommandId(id);
        addObjectCommand.setCreateBy(userId);
        addObjectCommand.setCreateName(userName);
        addObjectCommand.setUpdateBy(userId);
        addObjectCommand.setUpdateName(userName);
        objectCommandDao.insertSelective(addObjectCommand);
        return SysResult.success("添加成功");
    }

    @Override
    public SysResult<?> updateBusinessCommand(ObjectCommandParam param, Long userId, String userName) {
        Long businessId = param.getBusinessId();
        BusinessObject businessObject = businessObjectDao.selectByPrimaryKey(businessId);
        if (null == businessObject) {
            logger.warn("businessId:{}，业务对象不存在", businessId);
            return SysResult.fail("业务对象不存在");
        }
        Long id = param.getId();
        ObjectCommand objectCommand = objectCommandDao.selectByPrimaryKey(id);
        if (null  == objectCommand) {
            logger.warn("id:{}，指令不存在", id);
            return SysResult.fail("指令不存在");
        }
        Long commandId = objectCommand.getCommandId();
        Command command = commandDao.selectByPrimaryKey(commandId);
        if (null == command) {
            logger.warn("commandId:{}，指令不存在", commandId);
            return SysResult.fail("指令不存在");
        }
        Command updateCommand = new Command();
        updateCommand.setId(commandId);
        updateCommand.setSummary(param.getSummary());
        updateCommand.setName(param.getName());
        updateCommand.setIconUrl(param.getIconUrl());
        updateCommand.setUpdateBy(userId);
        updateCommand.setUpdateName(userName);
        int i = commandDao.updateByPrimaryKeySelective(updateCommand);
        if (i >= 1) {
            return SysResult.success("修改成功");
        }
        return SysResult.success("修改失败");
    }


    /**
     * 删除绑定的常用问题
     * @param id
     * @param userId
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
   public SysResult<?> deleteBusinessCommand(Long id, Long userId){
        ObjectCommand objectCommand = objectCommandDao.selectByPrimaryKey(id);
        if (null == objectCommand) {
            logger.warn("没有绑定该常用问题,id:【{}】", id);
            return SysResult.fail("没有绑定该常用问题");
        }
        Long createBy = objectCommand.getCreateBy();
        if (!createBy.equals(userId)){
            log.warn("不是自己创建的，不能删除，createBy:【{}】，userId:【{}】", createBy, userId);
            return SysResult.fail("不是自己创建的，不能删除");
        }
        int i = objectCommandDao.deleteByPrimaryKey(id);
        if (i >= 1) {
            commandDao.deleteByPrimaryKey(objectCommand.getCommandId());
            return SysResult.success("删除成功");
        }
        return SysResult.success("删除失败");
    }

    @Override
    public JSONObject selectBusinessCommandPageInfo(ObjectCommandParam param) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", Collections.emptyList());
        Integer count = commandDao.selectObjectCommandCount(param);
        if (count > 0) {
            resultObj.put("total", count);
            List<CommandVo> commandVos = commandDao.selectObjectCommandPageList(param);
            resultObj.put("list", commandVos);
        }
        return resultObj;
    }

    @Override
    public SysResult<?> getBusinessObjectPortalInfo(BusinessObjectParam param) {
        JSONObject resultObj = new JSONObject();
        Integer objectType = param.getObjectType();
        String objectId = param.getObjectId();
        if (null == objectType || StringUtils.isBlank(objectId)) {
            return SysResult.fail("参数不正确：objectId objectType  等参数不能为空");
        }
        BusinessObject businessObject = businessObjectDao.selectByObjectIdAndType(objectId, objectType);
        if (null  == businessObject) {
            log.warn("objectId:{}，objectType:{}，不存在", objectId, objectType);
            return SysResult.fail("该业务类型对象不存在或者已删除");
        }
        resultObj.put("info", businessObject);
        // 分页查询指令
        ObjectCommandParam commandParam = new ObjectCommandParam();
        commandParam.setPageNum(param.getPageNum());
        commandParam.setPageSize(param.getPageSize());
        commandParam.setBusinessId(businessObject.getId());
        resultObj.put("commandPageInfo", selectBusinessCommandPageInfo(commandParam));
        return SysResult.success(resultObj);
    }

    /**
     * ------------------------------------前台开始---------------------------------------
     **/







}
