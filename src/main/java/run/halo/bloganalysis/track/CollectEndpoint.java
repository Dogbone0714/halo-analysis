package run.halo.bloganalysis.track;

import static org.springframework.web.reactive.function.server.RequestPredicates.POST;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.bloganalysis.Settings;
import run.halo.bloganalysis.SettingsService;
import run.halo.bloganalysis.analytics.SiteService;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.store.PageView;

/** 接收前台統計程式送出的瀏覽與閱讀進度。不論是否計入都回傳 204，不透露排除規則。 */
@Component
public class CollectEndpoint implements CustomEndpoint {

    private static final Logger log = LoggerFactory.getLogger(CollectEndpoint.class);
    private static final Duration COOKIE_AGE = Duration.ofDays(400);
    /** 每個 IP 每分鐘最多接受的請求數，避免有人灌爆磁碟。 */
    private static final int MAX_PER_MINUTE = 120;

    private final EventStore store;
    private final SettingsService settings;
    private final SiteService site;
    private final Map<String, AtomicInteger> requests = new ConcurrentHashMap<>();
    private volatile long minute;

    /** {@code type}：view 開啟頁面、engage 閱讀進度、off／on 停止或恢復統計這個瀏覽器。 */
    record Payload(String type, String id, String path, String referrer, String utm, Integer depth,
                   Integer seconds) {
    }

    public CollectEndpoint(EventStore store, SettingsService settings, SiteService site) {
        this.store = store;
        this.settings = settings;
        this.site = site;
    }

    @Override
    public GroupVersion groupVersion() {
        return GroupVersion.parseAPIVersion("api.blog-analysis.halo.run/v1alpha1");
    }

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route(POST("/events"), this::collect);
    }

    private Mono<ServerResponse> collect(ServerRequest request) {
        return Mono.zip(request.bodyToMono(Payload.class), settings.get(), ClientInfo.isStaff())
            .flatMap(t -> handle(request, t.getT1(), t.getT2(), t.getT3()))
            .switchIfEmpty(noContent())
            .onErrorResume(e -> {
                log.debug("無法處理統計資料", e);
                return noContent();
            });
    }

    private Mono<ServerResponse> handle(ServerRequest request, Payload p, Settings s,
        boolean staff) {
        var http = request.exchange().getRequest();
        var ua = http.getHeaders().getFirst("User-Agent");
        var ip = ClientInfo.ip(http, s.ipSource());
        if (!s.enabled() || p.type() == null || UserAgents.isBot(ua) || !sameSite(request)
            || !allow(ip)) {
            return noContent();
        }
        var visitor = ClientInfo.visitor(http);
        if ("on".equals(p.type())) {
            return blocking(() -> {
                if (visitor != null) {
                    store.include(visitor, null);
                }
            }).then(respond(request, ClientInfo.IGNORE_COOKIE, "", Duration.ZERO));
        }
        if ("off".equals(p.type()) || s.excludeAdmins() && staff) {
            // 連同這個瀏覽器過去的紀錄一起排除，並記住它，登出後也不計入
            return blocking(() -> {
                if (visitor != null && !store.exclusions().visitors().contains(visitor)) {
                    store.exclude(visitor, null);
                }
            }).then(respond(request, ClientInfo.IGNORE_COOKIE, "1", COOKIE_AGE));
        }
        if (ClientInfo.ignored(http) || !validId(p.id())) {
            return noContent();
        }
        if ("engage".equals(p.type())) {
            return blocking(() -> store.engage(p.id(), clamp(p.depth(), 100),
                clamp(p.seconds(), 7200))).then(noContent());
        }
        var path = path(p.path());
        if (!"view".equals(p.type()) || path == null
            || s.excludePaths().stream().anyMatch(path::startsWith)) {
            return noContent();
        }
        var vid = visitor == null ? UUID.randomUUID().toString().replace("-", "") : visitor;
        var referrerHost = Sources.host(p.referrer());
        var source = Sources.classify(p.utm(), referrerHost, siteHost(request), ua);
        var country = http.getHeaders().getFirst("CF-IPCountry");
        return site.postAt(path).defaultIfEmpty("")
            .flatMap(post -> blocking(() -> {
                var now = Instant.now();
                if (!store.exclusions().matches(vid, ip)) {
                    store.add(new PageView(p.id(), now.toEpochMilli(), vid, ip, path,
                        post.isEmpty() ? null : post, source, referrerHost, UserAgents.device(ua),
                        UserAgents.browser(ua), UserAgents.os(ua),
                        country != null && country.matches("[A-Z]{2}") ? country : null, 0, 0));
                }
                store.purgeIps(s.ipRetentionDays(), now);
            }))
            .then(respond(request, ClientInfo.VISITOR_COOKIE, vid, COOKIE_AGE));
    }

    private static Mono<Void> blocking(Runnable task) {
        return Mono.<Void>fromRunnable(task).subscribeOn(Schedulers.boundedElastic());
    }

    private static Mono<ServerResponse> noContent() {
        return ServerResponse.noContent().build();
    }

    private static Mono<ServerResponse> respond(ServerRequest request, String name, String value,
        Duration age) {
        var headers = request.exchange().getRequest().getHeaders();
        boolean secure = "https".equalsIgnoreCase(request.uri().getScheme())
            || "https".equalsIgnoreCase(headers.getFirst("X-Forwarded-Proto"));
        return ServerResponse.noContent().cookie(ResponseCookie.from(name, value)
            .path("/").httpOnly(true).secure(secure).sameSite("Lax").maxAge(age).build()).build();
    }

    /** 只接受從自己網站送出的請求。 */
    private static boolean sameSite(ServerRequest request) {
        var fetchSite = request.headers().firstHeader("Sec-Fetch-Site");
        if (fetchSite != null) {
            return fetchSite.equals("same-origin");
        }
        var origin = Sources.host(request.headers().firstHeader("Origin"));
        return origin == null || origin.equals(siteHost(request));
    }

    private static String siteHost(ServerRequest request) {
        var host = request.headers().asHttpHeaders().getHost();
        return host == null ? null : host.getHostString().toLowerCase(java.util.Locale.ROOT);
    }

    private boolean allow(String ip) {
        long now = System.currentTimeMillis() / 60_000;
        if (now != minute) {
            minute = now;
            requests.clear();
        }
        return requests.computeIfAbsent(String.valueOf(ip), k -> new AtomicInteger())
            .incrementAndGet() <= MAX_PER_MINUTE;
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[0-9a-zA-Z-]{16,40}");
    }

    private static int clamp(Integer value, int max) {
        return value == null ? 0 : Math.clamp(value, 0, max);
    }

    /** 去掉查詢字串並解碼，讓同一篇文章只有一個路徑。 */
    static String path(String raw) {
        if (raw == null || !raw.startsWith("/") || raw.length() > 1000) {
            return null;
        }
        var path = raw.split("[?#]", 2)[0];
        try {
            path = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1)
            : path;
    }
}
