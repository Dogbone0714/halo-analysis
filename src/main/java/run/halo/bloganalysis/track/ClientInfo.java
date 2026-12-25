package run.halo.bloganalysis.track;

import java.util.Set;
import org.springframework.http.HttpCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import reactor.core.publisher.Mono;
import run.halo.bloganalysis.Settings.IpSource;
import run.halo.bloganalysis.store.Exclusions;

/** 從請求取得訪客識別、IP 與登入身分。 */
public final class ClientInfo {

    static final String VISITOR_COOKIE = "blog_analysis_vid";
    static final String IGNORE_COOKIE = "blog_analysis_ignore";

    /** 一般讀者的角色；有其他角色的帳號視為站方人員。 */
    private static final Set<String> READER_ROLES =
        Set.of("ROLE_anonymous", "ROLE_authenticated", "ROLE_guest");

    private ClientInfo() {
    }

    public static String ip(ServerHttpRequest request, IpSource source) {
        if (source != IpSource.HALO) {
            var headers = request.getHeaders();
            var cloudflare = Exclusions.normalize(headers.getFirst("CF-Connecting-IP"));
            if (cloudflare != null
                && (source == IpSource.CLOUDFLARE || headers.getFirst("CF-Ray") != null)) {
                return cloudflare;
            }
        }
        var remote = request.getRemoteAddress();
        return remote == null || remote.getAddress() == null ? null
            : remote.getAddress().getHostAddress();
    }

    static String visitor(ServerHttpRequest request) {
        var value = cookie(request, VISITOR_COOKIE);
        return value != null && value.matches("[0-9a-f]{32}") ? value : null;
    }

    static boolean ignored(ServerHttpRequest request) {
        return cookie(request, IGNORE_COOKIE) != null;
    }

    static Mono<Boolean> isStaff() {
        return ReactiveSecurityContextHolder.getContext()
            .mapNotNull(SecurityContext::getAuthentication)
            .map(ClientInfo::isStaff)
            .defaultIfEmpty(false);
    }

    static boolean isStaff(Authentication authentication) {
        return authentication.isAuthenticated() && authentication.getAuthorities().stream()
            .map(a -> String.valueOf(a.getAuthority()))
            .anyMatch(a -> a.startsWith("ROLE_") && !READER_ROLES.contains(a));
    }

    private static String cookie(ServerHttpRequest request, String name) {
        HttpCookie cookie = request.getCookies().getFirst(name);
        return cookie == null ? null : cookie.getValue();
    }
}
