package run.halo.bloganalysis.analytics;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.bloganalysis.analytics.Advice.PostRef;
import run.halo.bloganalysis.analytics.Advice.Priority;
import run.halo.bloganalysis.mcp.PluginToolBridge;
import run.halo.bloganalysis.store.EventStore;

/** 後台與 MCP 工具共用的分析功能。 */
@Component
public class AnalysisService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);
    /** 建議固定使用近 30 天的資料，不隨畫面上選的期間改變。 */
    private static final int ADVICE_DAYS = 30;

    private final EventStore store;
    private final SiteService site;
    private final ObjectProvider<PluginToolBridge> bridge;

    /** 某個外掛提供的建議；{@code plugin} 為 null 表示沒有安裝或呼叫失敗。 */
    private record Linked(String plugin, List<Advice> items) {
    }

    public AnalysisService(EventStore store, SiteService site,
        ObjectProvider<PluginToolBridge> bridge) {
        this.store = store;
        this.site = site;
        this.bridge = bridge;
    }

    public Mono<Report> report(int days) {
        return Mono.zip(Mono.fromCallable(store::snapshot)
                .subscribeOn(Schedulers.boundedElastic()), site.get())
            .publishOn(Schedulers.parallel())
            .map(t -> Analyzer.report(t.getT1(), t.getT2(), days, Instant.now()));
    }

    public Mono<Advice.Advices> suggestions() {
        return Mono.zip(site.get(), report(ADVICE_DAYS)).flatMap(t -> {
            var base = Advisor.advise(t.getT1(), t.getT2(), Instant.now());
            return Flux.concat(
                    linked("taiwanization", wording(t.getT1())),
                    linked("series-guide", series()),
                    linked("data-freshness-alert", freshness()))
                .collectList()
                .map(all -> {
                    var items = new ArrayList<>(base.items());
                    all.forEach(l -> items.addAll(l.items()));
                    return new Advice.Advices(Advisor.sorted(items), base.pending(),
                        all.stream().map(Linked::plugin).toList());
                });
        });
    }

    /** 檢查草稿；提供 {@code postName} 時改為檢查該文章的已發布版本。 */
    public Mono<DraftChecker.Result> check(String postName, DraftChecker.Draft draft) {
        Mono<DraftChecker.Draft> source = postName == null || postName.isBlank()
            ? Mono.just(draft)
            : site.get().flatMap(s -> Mono.justOrEmpty(
                    s.posts().stream().filter(p -> p.name().equals(postName)).findFirst()))
                .switchIfEmpty(Mono.error(new IllegalArgumentException("找不到這篇文章")))
                .flatMap(p -> site.content(p).defaultIfEmpty("").map(html ->
                    new DraftChecker.Draft(p.title(), p.autoExcerpt() ? "" : p.excerpt(), html)));
        return source.flatMap(d -> {
            var result = DraftChecker.check(d);
            if (d.title() == null || d.title().isBlank()) {
                return Mono.just(result);
            }
            return convert(d.title())
                .map(converted -> DraftChecker.withWording(result,
                    converted.equals(d.title()) ? null : converted))
                .onErrorResume(e -> Mono.empty())
                .defaultIfEmpty(result);
        });
    }

    private Mono<Linked> linked(String plugin, Mono<List<Advice>> items) {
        return items.map(list -> new Linked(plugin, list)).onErrorResume(e -> {
            log.warn("無法使用外掛 {} 的資料：{}", plugin, e.toString());
            return Mono.empty();
        });
    }

    private Mono<Map<String, Object>> call(String tool, Map<String, Object> arguments) {
        var available = bridge.getIfAvailable();
        return available == null ? Mono.empty() : available.call(tool, arguments);
    }

    private Mono<String> convert(String text) {
        return call("taiwanization__convert_text",
            Map.of("content", text, "phrasesOnTraditional", true))
            .mapNotNull(r -> r.get("content") instanceof String s ? s : null)
            .map(converted -> keepTai(text, converted));
    }

    /** 「台」與「臺」在台灣都通用，不視為用語錯誤。 */
    static String keepTai(String original, String converted) {
        if (original.length() != converted.length()) {
            return original.contains("臺") ? converted : converted.replace('臺', '台');
        }
        var sb = new StringBuilder(converted);
        for (int i = 0; i < sb.length(); i++) {
            if (original.charAt(i) == '台' && sb.charAt(i) == '臺') {
                sb.setCharAt(i, '台');
            }
        }
        return sb.toString();
    }

    private Mono<List<Advice>> wording(Site site) {
        var posts = site.publicPosts().stream()
            .filter(p -> p.title() != null && !p.title().isBlank()).toList();
        if (posts.isEmpty()) {
            return Mono.empty();
        }
        // 一次送出所有標題，避免每篇呼叫一次
        var titles = posts.stream().map(p -> p.title().replaceAll("\\R", " ")).toList();
        return convert(String.join("\n", titles)).map(converted -> {
            var lines = converted.split("\n", -1);
            var refs = new ArrayList<PostRef>();
            for (int i = 0; i < titles.size() && lines.length == titles.size(); i++) {
                if (!lines[i].equals(titles.get(i))) {
                    var p = posts.get(i);
                    refs.add(new PostRef(p.name(), p.title(), p.permalink(), "建議：" + lines[i]));
                }
            }
            return refs.isEmpty() ? List.of() : List.of(new Advice(Advisor.SEO, Priority.LOW,
                "%d 篇標題可能有不符合台灣習慣的用語".formatted(refs.size()),
                "由「台灣在地化」外掛比對詞庫得出，專有名詞可能誤判。",
                "確認後再修改；不需要轉換的詞可以加到該外掛的自訂詞庫。",
                List.copyOf(refs.subList(0, Math.min(8, refs.size())))));
        });
    }

    private Mono<List<Advice>> series() {
        return call("series-guide__list_series", Map.of()).map(result -> {
            var refs = maps(result.get("series")).stream().filter(s -> {
                var time = s.get("latestTime");
                return time != null && ChronoUnit.DAYS.between(
                    OffsetDateTime.parse(time.toString()).toInstant(), Instant.now()) > 60;
            }).limit(8).map(s -> {
                var latest = s.get("latest") instanceof Map<?, ?> m ? m : Map.of();
                return new PostRef(text(latest.get("postName")), text(s.get("name")),
                    text(latest.get("permalink")), "共 %s 篇，最近一篇 %s".formatted(s.get("total"),
                    text(s.get("latestTime")).substring(0, 10)));
            }).toList();
            return refs.isEmpty() ? List.of() : List.of(new Advice(Advisor.NEXT_TOPIC,
                Priority.MEDIUM, "%d 個系列超過 60 天沒有新文章".formatted(refs.size()),
                "由「系列文導覽」外掛的系列資料得出。",
                "挑一個還有人看的系列寫下一集；已經完結的，可以在最後一篇註明。", refs));
        });
    }

    private Mono<List<Advice>> freshness() {
        return call("data-freshness-alert__list_posts",
            Map.of("published", true, "status", List.of("EXPIRED", "DUE_SOON"), "limit", 8))
            .map(result -> {
                var refs = maps(result.get("items")).stream().map(i -> new PostRef(
                    text(i.get("postName")), text(i.get("title")), text(i.get("permalink")),
                    "應在 " + text(i.get("nextReviewDate")) + " 前確認")).toList();
                return refs.isEmpty() ? List.of() : List.of(new Advice(Advisor.REFRESH,
                    Priority.HIGH, "%d 篇文章的資料需要重新確認".formatted(refs.size()),
                    "由「資料時效提醒」外掛的查核日期得出。",
                    "確認內容仍然正確後，在該外掛標記為已查核。", refs));
            });
    }

    private static List<Map<?, ?>> maps(Object value) {
        var result = new ArrayList<Map<?, ?>>();
        if (value instanceof Iterable<?> list) {
            list.forEach(o -> {
                if (o instanceof Map<?, ?> m) {
                    result.add(m);
                }
            });
        }
        return result;
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }
}
