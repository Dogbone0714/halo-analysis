package run.halo.bloganalysis.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.bloganalysis.analytics.AnalysisService;
import run.halo.bloganalysis.analytics.DraftChecker;
import run.halo.bloganalysis.analytics.Report;
import run.halo.bloganalysis.console.ConsoleEndpoint;
import run.halo.mcpserver.api.McpToolAnnotations;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolException;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolProvider;
import run.halo.mcpserver.api.McpToolResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * 提供給官方 MCP Server 的分析工具，對外名稱為 {@code blog-analysis__<name>}。全部唯讀，且不含 IP 與訪客識別碼。
 *
 * <p>不可加上 {@code @Component}：必須由 {@link McpToolConfiguration} 依條件註冊。
 */
public class AnalysisMcpToolProvider implements McpToolProvider {

    private static final String CATEGORY = "部落格分析";
    private static final int MAX_CONTENT_LENGTH = 200_000;
    private static final Map<String, Object> DAYS = Map.of("type", "integer",
        "enum", List.of(1, 7, 30, 90, 365), "default", 30,
        "description", "Period length in days, ending today (Asia/Taipei). 1 means today.");

    private final AnalysisService analysis;
    private final PluginToolBridge bridge;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    public AnalysisMcpToolProvider(AnalysisService analysis, PluginToolBridge bridge) {
        this.analysis = analysis;
        this.bridge = bridge;
    }

    @Override
    public Flux<McpToolDefinition> tools() {
        return Flux.just(
            tool("get_overview", "Get blog traffic overview",
                "Views, visitors, sessions, comments, upvotes, finish rate and average reading "
                    + "seconds for a period, each with the previous period of equal length. "
                    + "previous is null when tracking does not cover it yet. totalVisits is "
                    + "Halo's own all-time counter and is not comparable with views.",
                "流量總覽", "期間內的瀏覽、訪客、造訪、留言、按讚與讀完率，並與前期比較。",
                schema(props("days", DAYS)),
                i -> report(i, r -> props("overview", r.overview(), "sources", r.sources(),
                    "devices", r.devices(), "countries", r.countries()))),
            tool("get_trends", "Get blog growth trends",
                "Daily views and visitors for a period (hourly when days=1), and posts published "
                    + "per month since the first post. hours is a weekday (0=Monday) by hour matrix "
                    + "of views.",
                "成長曲線", "每日流量、每月發文數與熱門時段。",
                schema(props("days", DAYS)),
                i -> report(i, r -> props("trend", r.trend(), "months", r.months(),
                    "hours", r.hours()))),
            tool("get_reading_funnel", "Get reading funnel",
                "Sessions remaining at each step: visit, open a post, read half, finish, then read "
                    + "another post or interact. Each step requires the previous one.",
                "閱讀漏斗", "從進站到讀完、繼續閱讀或互動，每一步留下多少造訪。",
                schema(props("days", DAYS)),
                i -> report(i, r -> props("funnel", r.funnel()))),
            tool("get_content_pyramid", "Get content pyramid",
                "Published posts ranked by views and split into the top 10%, the next 30% and the "
                    + "remaining 60%, with each tier's share of views. metric tells which counter "
                    + "was used; tooNew is the number of posts under 14 days old left out.",
                "內容金字塔", "把文章依瀏覽分成爆紅、穩定、待加強三層。",
                schema(props("days", DAYS)),
                i -> report(i, r -> props("pyramid", r.pyramid()))),
            tool("list_post_performance", "List post performance",
                "Per-post views, visitors, finish rate, reading time, comments and upvotes, plus "
                    + "category and tag performance. Use the post name with halo_get_post to read "
                    + "the post itself.",
                "文章表現", "每篇文章的瀏覽、讀完率與互動，以及分類和標籤表現。",
                schema(props("days", DAYS,
                    "limit", Map.of("type", "integer", "minimum", 1, "maximum", 200,
                        "default", 50))),
                i -> report(i, r -> props("total", r.posts().size(), "posts",
                    r.posts().stream().limit(integer(i, "limit", 50)).toList(),
                    "categories", r.categories(), "tags", r.tags()))),
            tool("get_writing_suggestions", "Get blog growth and writing suggestions",
                "Rule-based suggestions with evidence: what to write next, which old posts to "
                    + "refresh, when to publish, and titles or excerpts to fix. pending lists what "
                    + "cannot be judged yet for lack of data. Also uses the Taiwan localization, "
                    + "series guide and data freshness plugins when they are installed.",
                "發展與寫作建議", "依資料提出下一篇主題、舊文更新、發文時間與標題建議。",
                schema(props()),
                i -> analysis.suggestions().map(this::result)),
            tool("check_draft", "Check a draft",
                "Check title length, excerpt, structure, images, links and Taiwan wording. Pass "
                    + "postName to check a published post, or title, excerpt and content (HTML or "
                    + "Markdown) for a draft. Nothing is saved.",
                "寫作檢查", "檢查草稿或已發布文章的標題、摘要、結構與用語，不會儲存。",
                schema(props("postName", Map.of("type", "string"),
                    "title", Map.of("type", "string", "maxLength", 500),
                    "excerpt", Map.of("type", "string", "maxLength", 5000),
                    "content", Map.of("type", "string", "maxLength", MAX_CONTENT_LENGTH))),
                this::checkDraft),
            tool("list_linked_tools", "List tools of other plugins",
                "List MCP tools contributed by other Halo plugins that can be combined with this "
                    + "analysis. Call them directly by protocolName if the access key allows it.",
                "可串接的外掛工具", "列出其他外掛提供的 MCP 工具。",
                schema(props()),
                i -> bridge.tools().map(t -> props("protocolName", t.protocolName(),
                        "title", t.title(), "description", t.description(),
                        "readOnly", t.readOnly()))
                    .collectList().map(list -> result(props("tools", list)))));
    }

    private Mono<McpToolResult> report(McpToolInvocation invocation,
        Function<Report, Map<String, Object>> view) {
        int days = integer(invocation, "days", 30);
        if (!ConsoleEndpoint.RANGES.contains(days)) {
            throw invalid("days must be 1, 7, 30, 90 or 365");
        }
        return analysis.report(days).map(r -> {
            var content = props("days", r.days(), "from", r.from(), "to", r.to(),
                "trackingSince", r.trackingSince(), "trackedDays", r.trackedDays());
            content.putAll(view.apply(r));
            return result(content);
        });
    }

    private Mono<McpToolResult> checkDraft(McpToolInvocation invocation) {
        var postName = string(invocation, "postName");
        var title = string(invocation, "title");
        var content = string(invocation, "content");
        if (postName == null && title == null && content == null) {
            throw invalid("Provide postName, or title and content");
        }
        if (content != null && content.length() > MAX_CONTENT_LENGTH) {
            throw invalid("content must be at most " + MAX_CONTENT_LENGTH + " characters");
        }
        return analysis.check(postName,
                new DraftChecker.Draft(title, string(invocation, "excerpt"), content))
            .onErrorMap(IllegalArgumentException.class, e -> invalid("Post not found: " + postName))
            .map(this::result);
    }

    /** 轉成一般的 Map，讓 MCP Server 不需要認得這個外掛的類別。 */
    @SuppressWarnings("unchecked")
    private McpToolResult result(Object value) {
        return McpToolResult.success(
            (Map<String, Object>) JsonMapper.shared().convertValue(value, Map.class));
    }

    private McpToolDefinition tool(String name, String title, String description,
        String displayTitle, String displayDescription, Map<String, Object> inputSchema,
        Function<McpToolInvocation, Mono<McpToolResult>> handler) {
        return McpToolDefinition.builder()
            .name(name)
            .title(title)
            .description(description)
            .displayTitle(displayTitle)
            .displayDescription(displayDescription)
            .category(CATEGORY)
            .inputSchema(inputSchema)
            .annotations(McpToolAnnotations.readOnly(title))
            .permission(this::authenticated)
            // defer：讓同步拋出的參數錯誤也以 Mono error 回傳
            .handler(invocation -> Mono.defer(() -> handler.apply(invocation)))
            .build();
    }

    private Mono<Boolean> authenticated(McpToolInvocation invocation) {
        return ReactiveSecurityContextHolder.getContext()
            .mapNotNull(SecurityContext::getAuthentication)
            .map(trustResolver::isAuthenticated)
            .defaultIfEmpty(false);
    }

    private static int integer(McpToolInvocation invocation, String name, int fallback) {
        var value = invocation.arguments().get(name);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        throw invalid(name + " must be an integer");
    }

    private static String string(McpToolInvocation invocation, String name) {
        var value = invocation.arguments().get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return s.isBlank() ? null : s;
        }
        throw invalid(name + " must be a string");
    }

    private static McpToolException invalid(String message) {
        return new McpToolException("INVALID_ARGUMENT", message);
    }

    private static Map<String, Object> schema(Map<String, Object> properties) {
        return props("type", "object", "properties", properties, "additionalProperties", false);
    }

    private static Map<String, Object> props(Object... keyValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
