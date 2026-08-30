package com.nxin.chatbot.es.service;

import com.nxin.common.entity.SysResult;
import org.springframework.web.multipart.MultipartFile;

/**
 * @author jinxianglong
 */
public interface SysEsService {

    /**
     * 导入
     */
    SysResult<?> importDoc(MultipartFile file) throws Exception;


    /**
     * 搜索接口
     *
     * @param keyword 关键字
     * @param pageNumber 分页
     * @param pageSize 每页条数
     * @return 结果
     */
    SysResult<?> searchByKeyword(String keyword, Integer pageNumber, Integer pageSize)
            throws Exception;
}
