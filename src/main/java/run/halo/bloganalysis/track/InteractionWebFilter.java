package run.halo.bloganalysis.track;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.security.AdditionalWebFilter;
import run.halo.bloganalysis.SettingsService;
import run.halo.bloganalysis.analytics.SiteService;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.store.Interaction;

/** 記錄讀者成功送出的按讚與留言。文章由 Referer 判斷，不讀取請求內容。 */
@Component
public class InteractionWebFilter implements AdditionalWebFilter {

    private static final Logger log = LoggerFactory.getLogger(InteractionWebFilter.class);
    private static final String API = "/apis/api.halo.run/v1alpha1/";
    private static final Pattern COMMENT =
        Pattern.compile(Pattern.quote(API) + "comments(/[^/]+/reply)?");

    private final EventStore store;
    private final SettingsService settings;
    private final SiteService site;

    public InteractionWebFilter(EventStore store, SettingsService settings, SiteService site) {
        this.store = store;
        this.settings = settings;
        this.site = site;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var type = type(request);
        var visitor = ClientInfo.visitor(request);
        if (type == null || visitor == null || ClientInfo.ignored(request)) {
            return chain.filter(exchange);
        }
        return chain.filter(exchange).then(Mono.defer(() -> {
            var status = exchange.getResponse().getStatusCode();
            if (status != null && !status.is2xxSuccessful()) {
                return Mono.empty();
            }
            return record(request, type, visitor).onErrorResume(e -> {
                log.warn("無法記錄讀者互動：{}", e.getMessage());
                return Mono.empty();
            });
        }));
    }

    static String type(ServerHttpRequest request) {
        if (request.getMethod() != HttpMethod.POST) {
            return null;
        }
        var path = request.getPath().value();
        if (path.equals(API + "trackers/upvote")) {
            return "upvote";
        }
        return COMMENT.matcher(path).matches() ? "comment" : null;
    }

    private Mono<Void> record(ServerHttpRequest request, String type, String visitor) {
        var referer = request.getHeaders().getFirst("Referer");
        var path = referer == null ? null
            : CollectEndpoint.path(referer.replaceFirst("^https?://[^/]+", ""));
        return Mono.zip(settings.get(), path == null ? Mono.just("")
                : site.postAt(path).defaultIfEmpty(""))
            .filter(t -> t.getT1().enabled())
            .flatMap(t -> Mono.<Void>fromRunnable(() -> {
                var ip = ClientInfo.ip(request, t.getT1().ipSource());
                if (!store.exclusions().matches(visitor, ip)) {
                    store.add(new Interaction(System.currentTimeMillis(), visitor, ip, type,
                        t.getT2().isEmpty() ? null : t.getT2()));
                }
            }).subscribeOn(Schedulers.boundedElastic()));
    }
}
