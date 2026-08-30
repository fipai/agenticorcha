package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.DigitalExpertMindsetDao;
import com.nxin.chatbot.digital.dao.ExpertMindsetDetailDao;
import com.nxin.chatbot.digital.dao.ExpertMindsetTypeDao;
import com.nxin.chatbot.digital.domain.ExpertMindsetType;
import com.nxin.chatbot.digital.domain.ExpertMindsetTypeParam;
import com.nxin.chatbot.digital.service.DigitalExpertMindsetService;
import com.nxin.chatbot.digital.service.ExpertMindsetTypeService;
import com.nxin.chatbot.digital.vo.DigitalExpertMindsetVo;
import com.nxin.chatbot.digital.vo.ExpertMindsetDetailVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * 管理：专家分析
 *
 * @author wyy
 * @date 2024/04/28 14:20:21
 **/
@Service
@Slf4j
public class ExpertMindsetTypeServiceImpl implements ExpertMindsetTypeService {

    @Resource
    private ExpertMindsetTypeDao expertMindsetTypeDao;
    @Resource
    private DigitalExpertMindsetDao digitalExpertMindsetDao;
    @Resource
    private ExpertMindsetDetailDao expertMindsetDetailDao;
    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;


    @Override
    public SysResult insertExpertMindset(ExpertMindsetTypeParam expertMindsetTypeParam) {
        int i = expertMindsetTypeDao.insertSelective(expertMindsetTypeParam);
        return SysResult.success("新增成功！");
    }

    @Override
    public SysResult deleteExpertMindset(ExpertMindsetTypeParam expertMindsetTypeParam) {
        Long id = expertMindsetTypeParam.getId();
        if (null == id) {
            return SysResult.fail("id为空！");
        }
        ExpertMindsetType selectByPrimaryKey = expertMindsetTypeDao.selectByPrimaryKey(id);
        Long createrBoId = selectByPrimaryKey.getCreaterBoId();
        if (!createrBoId.equals(expertMindsetTypeParam.getCreaterBoId())){
            log.warn("不是自己创建的不能删除,param:【{}】", selectByPrimaryKey);
            return SysResult.fail("不是自己创建的不能删除！");
        }
        List<ExpertMindsetDetailVo> expertMindsetDetailVos = expertMindsetDetailDao.selectListByType(id);
        if (!CollectionUtils.isEmpty(expertMindsetDetailVos)){
            log.warn("存在关联的专家分析不能删除，size:【{}】", expertMindsetDetailVos.size());
            return SysResult.fail("存在关联的专家分析不能删除！");
        }
        int num = expertMindsetTypeDao.deleteByPrimaryKey(id);
        if (num > 0) {
            return SysResult.success("删除成功！");
        }
        return SysResult.fail("删除失败！");
    }

    @Override
    public SysResult getType(Long mindsetId) {
        return SysResult.success(expertMindsetTypeDao.selectByPrimaryKey(mindsetId));
    }

    @Override
    public SysResult updateType(ExpertMindsetTypeParam expertMindsetTypeParam) {
        Long id = expertMindsetTypeParam.getId();
        List<DigitalExpertMindsetVo> expertMindsetListByMindsetType = digitalExpertMindsetDao.getExpertMindsetListByMindsetType(id);
        expertMindsetTypeDao.updateByPrimaryKeySelective(expertMindsetTypeParam);
        if (!CollectionUtils.isEmpty(expertMindsetListByMindsetType)) {
            expertMindsetListByMindsetType.forEach(item -> {
                digitalExpertMindsetService.deleteHumanExpertMindsetCache(item.getHumanId());
            });

        }
        return SysResult.success("更新成功！");
    }

    @Override
    public SysResult getList(ExpertMindsetTypeParam param){
        return SysResult.success(expertMindsetTypeDao.getList(param));
    }


    @Override
    public List<ExpertMindsetType> initOptions(){
        ExpertMindsetTypeParam param = new ExpertMindsetTypeParam();
        return expertMindsetTypeDao.getList(param);
    }
}
