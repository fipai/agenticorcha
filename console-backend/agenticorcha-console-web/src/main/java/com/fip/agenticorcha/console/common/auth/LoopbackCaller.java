package com.fip.agenticorcha.console.common.auth;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Set;

/**
 * 判断请求是不是「本机发来的」。
 *
 * <p>MOCK 模式靠请求头造身份({@code X-Mock-User} → 默认主体带
 * {@code admin} + {@code platform_admin}),所以「谁能造身份」就是安全边界。
 * 只有本机调用方可以享受这个能力 —— 远端任何人只要发一个
 * {@code X-Mock-User: whoever} 就能自称管理员。
 *
 * <p>判据是<b>两条同时成立</b>:
 * <ol>
 *   <li>直连对端 {@code remoteAddr} 是回环地址;</li>
 *   <li>{@code X-Forwarded-For} / {@code X-Real-IP} 里的<b>每一个</b>条目都是回环地址。</li>
 * </ol>
 *
 * <p>第 2 条不可省:nginx 的 {@code $proxy_add_x_forwarded_for} 会把客户端自带的 XFF
 * 放在最前面,所以只看第一条等于把判断交给攻击者。真实客户端 IP 一定出现在链上,
 * 非回环 ⇒ 判定为非本机。
 *
 * <p>旧实现在 Console 里只看 XFF 的第一条、且在有 XFF 时<b>完全不看</b>
 * {@code remoteAddr} —— 任何能连到端口的远端客户端,只要自带一个
 * {@code X-Forwarded-For: 127.0.0.1} 就能把判定整个骗过去。
 *
 * <p><b>白名单是有意保守的</b>:只认 {@code 127.0.0.1} / {@code ::1} /
 * {@code ::ffff:127.0.0.1} / {@code 0:0:0:0:0:0:0:1} / {@code localhost},
 * 不认整个 {@code 127.0.0.0/8}(例如 {@code 127.0.0.2})。
 * RFC 1122 把 {@code 127.0.0.0/8} 整个划为回环,但本判据是「谁能造身份」的
 * 安全边界 —— 误拒本机的一个罕见来源只是让它拿不到 MOCK 身份(fail-closed),
 * 而把白名单放宽只会让三份实现(Console / DecisionOps / DataCognis)开始漂移。
 */
public final class LoopbackCaller {

    private static final Set<String> LOOPBACK_ADDRESSES = Set.of(
            "127.0.0.1",
            "0:0:0:0:0:0:0:1",
            "::1",
            "::ffff:127.0.0.1",
            "localhost");

    private static final String[] FORWARDED_HEADERS = {"X-Forwarded-For", "X-Real-IP"};

    private LoopbackCaller() {
    }

    public static boolean isLoopback(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (remote == null || !isLoopbackAddress(remote)) {
            return false;
        }
        for (String header : FORWARDED_HEADERS) {
            Enumeration<String> values = request.getHeaders(header);
            if (values == null) {
                continue;
            }
            while (values.hasMoreElements()) {
                String raw = values.nextElement();
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                for (String part : raw.split(",")) {
                    String addr = part.trim();
                    if (addr.isEmpty()) {
                        continue;
                    }
                    if (!isLoopbackAddress(addr)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean isLoopbackAddress(String address) {
        String value = address.trim();
        if (value.startsWith("[")) {
            // [::1]:8080 形式
            int end = value.indexOf(']');
            if (end > 0) {
                value = value.substring(1, end);
            }
        }
        return LOOPBACK_ADDRESSES.contains(value.toLowerCase(Locale.ROOT));
    }
}
