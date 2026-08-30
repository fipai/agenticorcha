package com.nxin.chatbot.enterprise.service;

import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;

import java.util.Map;

/**
 * AgenticOrcha 平台域审计服务。
 */
public interface EnterprisePlatformAuditService {

    void recordAction(EnterpriseOrgContext org, Long operator, String action, String status, Map<String, Object> detail);

    Map<String, Object> list(EnterpriseOrgContext org, int pageNum, int pageSize);

    Map<String, Object> createExportTask(EnterpriseOrgContext org, Long operator, Map<String, Object> filters);

    Map<String, Object> getExportTask(EnterpriseOrgContext org, String taskId);
}
