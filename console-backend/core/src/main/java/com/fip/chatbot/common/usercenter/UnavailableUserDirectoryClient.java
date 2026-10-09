package com.fip.chatbot.common.usercenter;

import org.springframework.stereotype.Component;

/** 未配置用户目录时的安全降级实现，不阻断任务中心启动。 */
@Component
public class UnavailableUserDirectoryClient implements UserDirectoryClient {
    public ActionResult<UserArchive> getUserArchive(long boId) { return null; }
    public ActionResult<UserArchive> findByAuthorizedPhone(String phone) { return null; }
    public ActionResult<OrgDetail> getOrgDetail(long orgId) { return null; }
}
