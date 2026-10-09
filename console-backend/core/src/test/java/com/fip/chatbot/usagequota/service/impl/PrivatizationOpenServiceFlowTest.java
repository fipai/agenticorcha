package com.fip.chatbot.usagequota.service.impl;

import com.fip.chatbot.enterprise.service.EnterpriseHumanService;
import com.fip.chatbot.usagequota.UsageQuotaConstants;
import com.fip.chatbot.usagequota.client.AppMarketOpenFreeClient;
import com.fip.chatbot.usagequota.dao.OrgProductActivationDao;
import com.fip.chatbot.usagequota.dao.OrgTenantSystemConfigDao;
import com.fip.chatbot.usagequota.dao.OrgUsageActivationDao;
import com.fip.chatbot.usagequota.dao.OrgUsageQuotaConfigDao;
import com.fip.chatbot.usagequota.dao.OrgUsageQuotaPackageDao;
import com.fip.chatbot.usagequota.domain.OrgProductActivation;
import com.fip.chatbot.usagequota.domain.OrgTenantSystemConfig;
import com.fip.chatbot.usagequota.domain.OrgUsageActivation;
import com.fip.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import com.fip.chatbot.usagequota.domain.param.ActivationStatusParam;
import com.fip.chatbot.usagequota.domain.param.PrivatizationOpenParam;
import com.fip.chatbot.usagequota.domain.param.QuotaConfigSaveParam;
import com.fip.chatbot.usagequota.domain.param.TenantSystemConfigSaveParam;
import com.fip.chatbot.usagequota.domain.vo.PrivatizationOpenResult;
import com.fip.chatbot.usagequota.domain.vo.ProductActivationDetailVo;
import com.fip.common.entity.SysResult;
import com.fip.chatbot.common.usercenter.ActionResult;
import com.fip.chatbot.common.usercenter.OrgDetail;
import com.fip.chatbot.common.usercenter.UserDirectoryClient;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 开通 → 授额 → 系统配置 → 停用联动 全流程（内存模拟 Dao，不启 Spring）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PrivatizationOpenServiceFlowTest {

    @Mock
    private OrgProductActivationDao productActivationDao;
    @Mock
    private OrgUsageActivationDao usageActivationDao;
    @Mock
    private OrgUsageQuotaConfigDao quotaConfigDao;
    @Mock
    private OrgUsageQuotaPackageDao quotaPackageDao;
    @Mock
    private OrgTenantSystemConfigDao systemConfigDao;
    @Mock
    private EnterpriseHumanService enterpriseHumanService;
    @Mock
    private UserDirectoryClient userCenterClient;
    @Mock
    private AppMarketOpenFreeClient appMarketOpenFreeClient;
    @Mock
    private com.fip.chatbot.usagequota.service.UsageQuotaChecker usageQuotaChecker;

    @InjectMocks
    private PrivatizationOpenServiceImpl service;

    private final AtomicLong seq = new AtomicLong(1);
    private final List<OrgProductActivation> products = new ArrayList<>();
    private final List<OrgUsageActivation> usages = new ArrayList<>();
    private final List<OrgUsageQuotaConfig> quotas = new ArrayList<>();
    private final List<OrgTenantSystemConfig> configs = new ArrayList<>();

    @BeforeEach
    void setUp() {
        products.clear();
        usages.clear();
        quotas.clear();
        configs.clear();
        seq.set(1);

        Mockito.when(appMarketOpenFreeClient.openFree(Mockito.any()))
            .thenAnswer(inv -> {
                AppMarketOpenFreeClient.OpenFreeRequest req = inv.getArgument(0);
                return AppMarketOpenFreeClient.OpenFreeResult.ok(
                    "MKT-" + (req == null ? "0" : req.getNumericalOrder()));
            });

        Mockito.when(productActivationDao.selectByScopeAndProduct(Mockito.any(), Mockito.any(), Mockito.any()))
            .thenAnswer(inv -> products.stream()
                .filter(p -> p.getScopeType().equals(inv.getArgument(0))
                    && p.getScopeId().equals(inv.getArgument(1))
                    && p.getProductCode().equals(inv.getArgument(2)))
                .findFirst().orElse(null));
        Mockito.when(productActivationDao.insertSelective(Mockito.any())).thenAnswer(inv -> {
            OrgProductActivation p = inv.getArgument(0);
            p.setId(seq.getAndIncrement());
            products.add(p);
            return 1;
        });
        Mockito.when(productActivationDao.updateByPrimaryKeySelective(Mockito.any())).thenAnswer(inv -> {
            OrgProductActivation u = inv.getArgument(0);
            for (int i = 0; i < products.size(); i++) {
                if (products.get(i).getId().equals(u.getId())) {
                    if (u.getStatus() != null) {
                        products.get(i).setStatus(u.getStatus());
                    }
                    if (u.getQuotaGrantStatus() != null) {
                        products.get(i).setQuotaGrantStatus(u.getQuotaGrantStatus());
                    }
                    return 1;
                }
            }
            return 0;
        });
        Mockito.when(productActivationDao.selectByPrimaryKey(Mockito.anyLong())).thenAnswer(inv ->
            products.stream().filter(p -> p.getId().equals(inv.getArgument(0))).findFirst().orElse(null));

        Mockito.when(usageActivationDao.selectByScope(Mockito.any(), Mockito.any())).thenAnswer(inv ->
            usages.stream()
                .filter(u -> u.getScopeType().equals(inv.getArgument(0)) && u.getScopeId().equals(inv.getArgument(1)))
                .findFirst().orElse(null));
        Mockito.when(usageActivationDao.selectByProductActivationId(Mockito.anyLong())).thenAnswer(inv ->
            usages.stream()
                .filter(u -> inv.getArgument(0).equals(u.getProductActivationId()))
                .findFirst().orElse(null));
        Mockito.when(usageActivationDao.selectByPrimaryKey(Mockito.anyLong())).thenAnswer(inv ->
            usages.stream().filter(u -> u.getId().equals(inv.getArgument(0))).findFirst().orElse(null));
        Mockito.when(usageActivationDao.insertSelective(Mockito.any())).thenAnswer(inv -> {
            OrgUsageActivation u = inv.getArgument(0);
            u.setId(seq.getAndIncrement());
            usages.add(u);
            return 1;
        });
        Mockito.when(usageActivationDao.updateByPrimaryKeySelective(Mockito.any())).thenReturn(1);
        Mockito.when(usageActivationDao.updateStatusByProductActivationId(Mockito.anyLong(), Mockito.anyInt(), Mockito.anyLong()))
            .thenAnswer(inv -> {
                Long pid = inv.getArgument(0);
                Integer status = inv.getArgument(1);
                for (OrgUsageActivation u : usages) {
                    if (pid.equals(u.getProductActivationId())) {
                        u.setStatus(status);
                    }
                }
                return 1;
            });

        Mockito.when(quotaConfigDao.deleteByActivationId(Mockito.anyLong())).thenAnswer(inv -> {
            Long aid = inv.getArgument(0);
            quotas.removeIf(q -> aid.equals(q.getActivationId()));
            return 1;
        });
        Mockito.when(quotaConfigDao.insertSelective(Mockito.any())).thenAnswer(inv -> {
            OrgUsageQuotaConfig c = inv.getArgument(0);
            c.setId(seq.getAndIncrement());
            quotas.add(c);
            return 1;
        });
        Mockito.when(quotaConfigDao.selectByActivationId(Mockito.anyLong())).thenAnswer(inv ->
            quotas.stream().filter(q -> inv.getArgument(0).equals(q.getActivationId())).toList());

        Mockito.when(quotaPackageDao.updateStatusByProductActivationId(
            Mockito.anyLong(), Mockito.anyInt(), Mockito.anyLong())).thenReturn(1);

        Mockito.when(systemConfigDao.selectByProductActivationId(Mockito.anyLong())).thenAnswer(inv ->
            configs.stream()
                .filter(c -> inv.getArgument(0).equals(c.getProductActivationId()))
                .findFirst().orElse(null));
        Mockito.when(systemConfigDao.insertSelective(Mockito.any())).thenAnswer(inv -> {
            OrgTenantSystemConfig c = inv.getArgument(0);
            c.setId(seq.getAndIncrement());
            configs.add(c);
            return 1;
        });
        Mockito.when(systemConfigDao.updateByPrimaryKeySelective(Mockito.any())).thenAnswer(inv -> {
            OrgTenantSystemConfig u = inv.getArgument(0);
            for (int i = 0; i < configs.size(); i++) {
                if (configs.get(i).getId().equals(u.getId())) {
                    if (u.getPermissionMode() != null) {
                        configs.get(i).setPermissionMode(u.getPermissionMode());
                    }
                    if (u.getHumanInitStatus() != null) {
                        configs.get(i).setHumanInitStatus(u.getHumanInitStatus());
                    }
                    return 1;
                }
            }
            return 0;
        });
    }

    @Test
    void openGrantConfigThenDisable_fullFlow() {
        PrivatizationOpenParam open = new PrivatizationOpenParam();
        open.setScopeType(UsageQuotaConstants.SCOPE_ENTERPRISE);
        open.setScopeId("90001");
        open.setScopeName("测试企业");
        open.setParentGroupId("80001");
        open.setProductCode(UsageQuotaConstants.DEFAULT_PRODUCT_CODE);
        open.setProductName("大脑-only");
        open.setGrantQuota(true);
        open.setPermissionMode(UsageQuotaConstants.PERMISSION_LEGACY);

        SysResult<?> openRes = service.open(open, 1001L, "tester");
        Assertions.assertTrue(openRes.isSuccess(), openRes.getMsg());
        PrivatizationOpenResult body = (PrivatizationOpenResult) openRes.getData();
        Assertions.assertNotNull(body.getProductActivation().getId());
        Assertions.assertEquals(UsageQuotaConstants.DEFAULT_PRODUCT_CODE, body.getProductActivation().getProductCode());
        Assertions.assertEquals(UsageQuotaConstants.QUOTA_GRANTED, body.getProductActivation().getQuotaGrantStatus());
        Assertions.assertNotNull(body.getUsageActivation());
        Assertions.assertEquals(6, body.getQuotaConfigs().size());
        Assertions.assertNotNull(body.getSystemConfig());
        Assertions.assertEquals(UsageQuotaConstants.HUMAN_INIT_PENDING, body.getSystemConfig().getHumanInitStatus());

        Long productId = body.getProductActivation().getId();
        Long usageId = body.getUsageActivation().getId();

        QuotaConfigSaveParam saveQuota = new QuotaConfigSaveParam();
        saveQuota.setActivationId(usageId);
        SysResult<?> quotaRes = service.saveQuota(saveQuota, 1001L);
        Assertions.assertTrue(quotaRes.isSuccess(), quotaRes.getMsg());
        @SuppressWarnings("unchecked")
        List<OrgUsageQuotaConfig> saved = (List<OrgUsageQuotaConfig>) quotaRes.getData();
        Assertions.assertEquals(6, saved.size());

        TenantSystemConfigSaveParam cfgParam = new TenantSystemConfigSaveParam();
        cfgParam.setProductActivationId(productId);
        cfgParam.setPermissionMode(UsageQuotaConstants.PERMISSION_LEGACY);
        cfgParam.setAuthMode("CAS");
        cfgParam.setInitHuman(false);
        SysResult<?> cfgRes = service.saveSystemConfig(cfgParam, 1001L, "tester");
        Assertions.assertTrue(cfgRes.isSuccess(), cfgRes.getMsg());

        SysResult<?> detailRes = service.detail(productId);
        Assertions.assertTrue(detailRes.isSuccess());
        ProductActivationDetailVo detail = (ProductActivationDetailVo) detailRes.getData();
        Assertions.assertEquals(UsageQuotaConstants.STATUS_ACTIVE, detail.getStatus());
        Assertions.assertNotNull(detail.getUsageActivation());
        Assertions.assertEquals(6, detail.getQuotaConfigs().size());
        Assertions.assertNotNull(detail.getSystemConfig());

        ActivationStatusParam disable = new ActivationStatusParam();
        disable.setId(productId);
        disable.setStatus(UsageQuotaConstants.STATUS_INACTIVE);
        SysResult<?> disableRes = service.updateStatus(disable, 1001L);
        Assertions.assertTrue(disableRes.isSuccess(), disableRes.getMsg());
        Assertions.assertEquals(UsageQuotaConstants.STATUS_INACTIVE,
            usages.getFirst().getStatus());

        ArgumentCaptor<OrgUsageQuotaConfig> quotaCaptor = ArgumentCaptor.forClass(OrgUsageQuotaConfig.class);
        Mockito.verify(quotaConfigDao, Mockito.atLeast(6)).insertSelective(quotaCaptor.capture());
        Assertions.assertTrue(quotaCaptor.getAllValues().stream()
            .anyMatch(q -> UsageQuotaConstants.METRIC_TOKEN_TOTAL.equals(q.getMetricType())
                && UsageQuotaConstants.WINDOW_TOTAL.equals(q.getWindowKind())));
        Assertions.assertTrue(quotaCaptor.getAllValues().stream()
            .anyMatch(q -> UsageQuotaConstants.METRIC_REQUEST_COUNT.equals(q.getMetricType())
                && UsageQuotaConstants.WINDOW_TOTAL.equals(q.getWindowKind())));
    }

    @Test
    void open_rejectsMissingParentGroupForEnterprise() {
        Mockito.when(userCenterClient.getOrgDetail(90002L)).thenReturn(null);
        PrivatizationOpenParam open = new PrivatizationOpenParam();
        open.setScopeType(UsageQuotaConstants.SCOPE_ENTERPRISE);
        open.setScopeId("90002");
        open.setProductCode(UsageQuotaConstants.DEFAULT_PRODUCT_CODE);
        SysResult<?> res = service.open(open, 1L, "t");
        Assertions.assertTrue(res.isFail());
        Assertions.assertTrue(res.getMsg().contains("所属集团") || res.getMsg().contains("parentGroupId")
            || res.getMsg().contains("groupId"));
    }

    @Test
    void open_fillsParentGroupFromUserCenter() {
        OrgDetail detail = new OrgDetail();
        detail.setId(90003L);
        detail.setGroupId(80003L);
        detail.setName("自动补集团企业");
        detail.setGroupName("测试集团80003");
        ActionResult<OrgDetail> ar = new ActionResult<>(detail);
        Mockito.when(userCenterClient.getOrgDetail(90003L)).thenReturn(ar);

        PrivatizationOpenParam open = new PrivatizationOpenParam();
        open.setScopeType(UsageQuotaConstants.SCOPE_ENTERPRISE);
        open.setScopeId("90003");
        open.setProductCode(UsageQuotaConstants.DEFAULT_PRODUCT_CODE);
        open.setGrantQuota(true);
        SysResult<?> res = service.open(open, 1L, "t");
        Assertions.assertTrue(res.isSuccess(), res.getMsg());
        PrivatizationOpenResult body = (PrivatizationOpenResult) res.getData();
        Assertions.assertEquals("80003", body.getProductActivation().getParentGroupId());
    }

    @Test
    void open_defaultsProductCode() {
        PrivatizationOpenParam open = new PrivatizationOpenParam();
        open.setScopeType(UsageQuotaConstants.SCOPE_GROUP);
        open.setScopeId("80002");
        open.setScopeName("测试集团");
        open.setGrantQuota(true);
        SysResult<?> res = service.open(open, 1L, "t");
        Assertions.assertTrue(res.isSuccess(), res.getMsg());
        PrivatizationOpenResult body = (PrivatizationOpenResult) res.getData();
        Assertions.assertEquals(UsageQuotaConstants.DEFAULT_PRODUCT_CODE, body.getProductActivation().getProductCode());
    }
}
