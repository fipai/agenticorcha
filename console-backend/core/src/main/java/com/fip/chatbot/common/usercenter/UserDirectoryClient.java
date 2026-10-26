package com.fip.chatbot.common.usercenter;

/** AgenticOrcha 内部用户目录边界，后续可接入任意标准 HTTP/LDAP/SSO 实现。 */
public interface UserDirectoryClient {
    ActionResult<UserArchive> getUserArchive(long boId);
    ActionResult<UserArchive> findByAuthorizedPhone(String phone);
    ActionResult<OrgDetail> getOrgDetail(long orgId);
}
