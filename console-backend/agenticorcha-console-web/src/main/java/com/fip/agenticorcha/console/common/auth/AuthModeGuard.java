package com.fip.agenticorcha.console.common.auth;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 启动守卫:「认证模式是 MOCK」与「MOCK 开关是显式打开的」必须<b>同时</b>成立。
 *
 * <p>为什么需要这一层:
 * <ul>
 *   <li>{@code agenticorcha.auth.mode} 的旧默认值是 MOCK —— 属性缺失或空白都会落进 MOCK,
 *       而 MOCK 下身份 / 角色全部来自客户端请求头(默认主体带 admin + platform_admin)。
 *       这等于「没配就等于信任客户端」,是 fail-open。</li>
 *   <li>不能只靠 {@code application-prod.yml} 兜底:Spring Boot 的配置优先级里
 *       OS 环境变量(10)高于 profile 专属的 application.yml(13),
 *       所以 {@code AGENTICORCHA_AUTH_MODE=MOCK} 会把 prod profile 强制的 JWT 覆盖掉。
 *       而且 profile 名恰好叫 {@code prod} 也只是一层薄约定。</li>
 * </ul>
 *
 * <p>本守卫<b>不依赖 profile</b>,读的是最终解析后的值,
 * 因此「环境变量把 JWT 覆盖成 MOCK」这一条也逃不掉。
 *
 * <p>失败时机用 {@link InitializingBean}:它在 {@code finishBeanFactoryInitialization()}
 * 阶段触发,早于 {@code finishRefresh()} 里 Tomcat 打开端口 —— 端口开之前就拒绝启动。
 *
 * <p>注意 MOCK 模式下 {@code JwtAuthFilter} 是<b>整体 no-op</b>(不验 JWT),
 * 所以「mode=MOCK 且 mock.enabled=false」不是安全,是「全站 401」——
 * 那是失效,不是防护。宁可起不来并说清楚原因。
 */
@Component
public class AuthModeGuard implements InitializingBean {

    private final AuthModeResolver authModeResolver;
    private final boolean mockEnabled;

    public AuthModeGuard(AuthModeResolver authModeResolver,
                         @Value("${agenticorcha.auth.mock.enabled:false}") boolean mockEnabled) {
        this.authModeResolver = authModeResolver;
        this.mockEnabled = mockEnabled;
    }

    @Override
    public void afterPropertiesSet() {
        if (authModeResolver.isMock() && !mockEnabled) {
            throw new IllegalStateException(
                    "agenticorcha.auth.mode=MOCK but agenticorcha.auth.mock.enabled is not true. "
                            + "MOCK mode lets the caller forge identity from request headers "
                            + "(X-Mock-User), so it must be an explicit opt-in. "
                            + "Set agenticorcha.auth.mock.enabled=true for local development, "
                            + "or set agenticorcha.auth.mode=JWT. Refusing to start.");
        }
    }
}
