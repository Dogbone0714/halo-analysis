package run.halo.bloganalysis.console;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.bloganalysis.SettingsService;
import run.halo.bloganalysis.analytics.AnalysisService;
import run.halo.bloganalysis.analytics.DraftChecker;
import run.halo.bloganalysis.analytics.VisitorSummary;
import run.halo.bloganalysis.mcp.PluginToolBridge;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.store.Exclusions;
import run.halo.bloganalysis.track.ClientInfo;

/**
 * 後台介面使用的 API。
 *
 * <p>report、suggestions、drafts 可透過角色授權；visitors、exclusions（含 IP）與 mcp-tools
 * 沒有列在任何角色範本中，只有超級管理員能使用。
 */
@Component
public class ConsoleEndpoint implements CustomEndpoint {

    public static final Set<Integer> RANGES = Set.of(1, 7, 30, 90, 365);

    private final AnalysisService analysis;
    private final EventStore store;
    private final SettingsService settings;
    private final ObjectProvider<PluginToolBridge> bridge;

    record DraftRequest(String postName, String title, String excerpt, String content) {
    }

    record ExclusionRequest(String visitor, String ip, Boolean excluded) {
    }

    record ToolCall(String tool, Map<String, Object> arguments) {
    }

    record VisitorPage(List<VisitorSummary> items, int total, int page, int size) {
    }

    record ExclusionView(Set<String> visitors, Set<String> ips, String currentIp) {
    }

    record ToolList(boolean available, List<PluginToolBridge.Tool> items) {
    }

    public ConsoleEndpoint(AnalysisService analysis, EventStore store, SettingsService settings,
        ObjectProvider<PluginToolBridge> bridge) {
        this.analysis = analysis;
        this.store = store;
        this.settings = settings;
        this.bridge = bridge;
    }

    @Override
    public GroupVersion groupVersion() {
        return GroupVersion.parseAPIVersion("console.api.blog-analysis.halo.run/v1alpha1");
    }

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .GET("/report", this::report)
            .GET("/suggestions", r -> ok(analysis.suggestions()))
            .POST("/drafts", this::check)
            .GET("/visitors", this::visitors)
            .GET("/exclusions", this::exclusions)
            .POST("/exclusions", this::updateExclusions)
            .GET("/mcp-tools", r -> ok(tools()))
            .POST("/mcp-tools", this::callTool)
            .build();
    }

    private Mono<ServerResponse> report(ServerRequest request) {
        int days = number(request, "days", 30);
        if (!RANGES.contains(days)) {
            return Mono.error(bad("days 必須是 1、7、30、90 或 365"));
        }
        return ok(analysis.report(days));
    }

    private Mono<ServerResponse> check(ServerRequest request) {
        return request.bodyToMono(DraftRequest.class)
            .switchIfEmpty(Mono.error(() -> bad("缺少內容")))
            .flatMap(d -> ok(analysis.check(d.postName(),
                new DraftChecker.Draft(d.title(), d.excerpt(), d.content()))
                .onErrorMap(IllegalArgumentException.class, e -> bad(e.getMessage()))));
    }

    private Mono<ServerResponse> visitors(ServerRequest request) {
        int page = Math.max(1, number(request, "page", 1));
        int size = Math.clamp(number(request, "size", 20), 1, 100);
        var keyword = request.queryParam("keyword").orElse(null);
        return ok(Mono.fromCallable(() -> {
            var all = VisitorSummary.list(store.snapshot().views(), keyword);
            return new VisitorPage(all.stream().skip((page - 1L) * size).limit(size).toList(),
                all.size(), page, size);
        }).subscribeOn(Schedulers.boundedElastic()));
    }

    private Mono<ServerResponse> exclusions(ServerRequest request) {
        return ok(settings.get().map(s ->
                ClientInfo.ip(request.exchange().getRequest(), s.ipSource()))
            .defaultIfEmpty("")
            .flatMap(ip -> Mono.fromCallable(() -> {
                var e = store.exclusions();
                return new ExclusionView(e.visitors(), e.ips(), ip.isEmpty() ? null : ip);
            }).subscribeOn(Schedulers.boundedElastic())));
    }

    private Mono<ServerResponse> updateExclusions(ServerRequest request) {
        return request.bodyToMono(ExclusionRequest.class)
            .switchIfEmpty(Mono.error(() -> bad("缺少內容")))
            .flatMap(body -> {
                var ip = body.ip() == null ? null : Exclusions.normalize(body.ip());
                if (body.ip() != null && ip == null) {
                    return Mono.error(bad("IP 格式不正確，請輸入例如 203.0.113.5 或 203.0.113.0/24"));
                }
                if (ip == null && (body.visitor() == null
                    || !body.visitor().matches("[0-9a-f]{32}"))) {
                    return Mono.error(bad("請提供訪客或 IP"));
                }
                return Mono.fromRunnable(() -> {
                    if (Boolean.FALSE.equals(body.excluded())) {
                        store.include(body.visitor(), ip);
                    } else {
                        store.exclude(body.visitor(), ip);
                    }
                }).subscribeOn(Schedulers.boundedElastic()).then(exclusions(request));
            });
    }

    private Mono<ToolList> tools() {
        var available = bridge.getIfAvailable();
        return available == null ? Mono.just(new ToolList(false, List.of()))
            : available.tools().collectSortedList(
                java.util.Comparator.comparing(PluginToolBridge.Tool::protocolName))
                .map(list -> new ToolList(true, list));
    }

    private Mono<ServerResponse> callTool(ServerRequest request) {
        var available = bridge.getIfAvailable();
        if (available == null) {
            return Mono.error(bad("沒有安裝或啟用 MCP Server 外掛"));
        }
        return request.bodyToMono(ToolCall.class)
            .filter(c -> c.tool() != null)
            .switchIfEmpty(Mono.error(() -> bad("缺少工具名稱")))
            .flatMap(c -> ok(available.call(c.tool(),
                    c.arguments() == null ? Map.of() : c.arguments())
                .switchIfEmpty(Mono.error(() -> bad("找不到工具 " + c.tool())))
                .onErrorMap(e -> !(e instanceof ResponseStatusException),
                    e -> bad("工具執行失敗：" + e.getMessage()))));
    }

    private static Mono<ServerResponse> ok(Mono<?> body) {
        return body.flatMap(value -> ServerResponse.ok().bodyValue(value));
    }

    private static int number(ServerRequest request, String name, int fallback) {
        try {
            return request.queryParam(name).map(Integer::parseInt).orElse(fallback);
        } catch (NumberFormatException e) {
            throw bad(name + " 必須是整數");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
