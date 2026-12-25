package run.halo.bloganalysis.analytics;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import run.halo.bloganalysis.analytics.Advice.PostRef;
import run.halo.bloganalysis.analytics.Advice.Priority;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.track.Sources;

/** 依規則產生部落格發展與寫作建議。每一項都要附上依據，資料不足就說明還缺什麼。 */
public final class Advisor {

    public static final String GROWTH = "發展趨勢";
    public static final String NEXT_TOPIC = "下一篇寫什麼";
    public static final String REFRESH = "舊文更新";
    public static final String TIMING = "發文時間";
    public static final String SEO = "標題與摘要";
    public static final String ENGAGEMENT = "閱讀與互動";

    private static final String[] WEEKDAYS = {"一", "二", "三", "四", "五", "六", "日"};
    private static final int MAX_POSTS = 8;

    private final Site site;
    private final Report report;
    private final Instant now;
    private final List<Site.Post> posts;
    private final List<Advice> items = new ArrayList<>();
    private final List<String> pending = new ArrayList<>();

    private Advisor(Site site, Report report, Instant now) {
        this.site = site;
        this.report = report;
        this.now = now;
        this.posts = site.publicPosts();
    }

    public static Advice.Advices advise(Site site, Report report, Instant now) {
        var advisor = new Advisor(site, report, now);
        if (advisor.posts.isEmpty()) {
            return new Advice.Advices(List.of(), List.of("還沒有公開的文章，發布第一篇後就會開始分析。"),
                List.of());
        }
        advisor.growth();
        advisor.cadence();
        advisor.topics();
        advisor.refresh();
        advisor.timing();
        advisor.titles();
        advisor.reading();
        advisor.interaction();
        advisor.sources();
        return new Advice.Advices(sorted(advisor.items), List.copyOf(advisor.pending), List.of());
    }

    static List<Advice> sorted(List<Advice> items) {
        return items.stream().sorted(Comparator.comparing(Advice::priority)).toList();
    }

    private void growth() {
        var views = report.overview().views();
        if (views.previous() == null || views.previous() < 30) {
            pending.add("流量趨勢：需要兩段完整的 %d 天資料才能比較，目前累積 %d 天。"
                .formatted(report.days(), report.trackedDays()));
            return;
        }
        double change = views.value() / views.previous() - 1;
        if (Math.abs(change) < 0.1) {
            return;
        }
        boolean up = change > 0;
        add(GROWTH, up ? Priority.LOW : Priority.HIGH,
            "近 %d 天瀏覽%s %s".formatted(report.days(), up ? "成長" : "下滑", percent(Math.abs(change))),
            "本期 %,.0f 次，前期 %,.0f 次。".formatted(views.value(), views.previous()),
            up ? "看看是哪些文章帶來的流量，接著寫相關主題。"
                : "先看來源分布，確認是搜尋還是社群變少，再更新主要的入口文章。",
            topViewed());
    }

    private List<PostRef> topViewed() {
        return report.posts().stream().filter(p -> p.views() > 0).limit(3)
            .map(p -> new PostRef(p.name(), p.title(), p.permalink(), p.views() + " 次瀏覽"))
            .toList();
    }

    private void cadence() {
        var latest = posts.stream().map(Site.Post::publishTime).filter(t -> t != null)
            .max(Comparator.naturalOrder()).orElse(null);
        var scheduled = site.posts().stream().filter(Site.Post::scheduled).toList();
        long recent = posts.stream().filter(p -> p.publishTime() != null
            && days(p.publishTime()) < 30).count();
        if (!scheduled.isEmpty()) {
            var last = scheduled.stream().map(Site.Post::publishTime)
                .max(Comparator.naturalOrder()).get();
            add(GROWTH, Priority.LOW, "已排程 %d 篇，最晚到 %s".formatted(scheduled.size(), date(last)),
                "近 30 天發布了 %d 篇。".formatted(recent),
                "存稿充足，這段時間可以把力氣放在更新舊文與改善標題。", List.of());
        } else if (latest != null && days(latest) > 14) {
            add(GROWTH, Priority.HIGH, "已經 %d 天沒有發文，也沒有排程".formatted(days(latest)),
                "最近一篇發布於 " + date(latest) + "。",
                "先排定下一篇的日期。固定頻率比一次發很多篇更容易留住讀者。", List.of());
        }
    }

    private void topics() {
        double average = Analyzer.dailyVisits(posts, now);
        long mature = posts.stream().filter(this::mature).count();
        if (mature < 10 || average <= 0) {
            pending.add("主題建議：需要至少 10 篇發布滿 14 天的文章，目前 %d 篇。".formatted(mature));
            return;
        }
        better(Site.Post::categories, "分類", average);
        better(Site.Post::tags, "標籤", average);

        var best = posts.stream().filter(this::mature)
            .filter(p -> Analyzer.dailyVisits(p, now) >= average * 1.5)
            .sorted(Comparator.comparingDouble((Site.Post p) -> Analyzer.dailyVisits(p, now))
                .reversed()).limit(3).toList();
        if (!best.isEmpty()) {
            add(NEXT_TOPIC, Priority.MEDIUM, "替表現最好的文章寫續篇",
                "這幾篇平均每天的瀏覽是全站平均的 1.5 倍以上。",
                "可以寫常見問題、進階篇或最新變動，並在兩篇文章互相放連結。",
                best.stream().map(p -> ref(p, daily(p))).toList());
        }
    }

    private void better(java.util.function.Function<Site.Post, List<String>> names, String kind,
        double average) {
        var mature = posts.stream().filter(this::mature).toList();
        Analyzer.groups(mature, names, Map.of(), now).stream()
            .filter(g -> g.posts() >= 3 && g.dailyVisits() >= average * 1.3)
            .max(Comparator.comparingDouble(Report.Group::dailyVisits))
            .ifPresent(g -> {
                var examples = mature.stream().filter(p -> names.apply(p).contains(g.name()))
                    .sorted(Comparator.comparingDouble(
                        (Site.Post p) -> Analyzer.dailyVisits(p, now)).reversed()).limit(3)
                    .map(p -> ref(p, daily(p))).toList();
                add(NEXT_TOPIC, Priority.HIGH, "多寫「%s」%s的文章".formatted(g.name(), kind),
                    "%d 篇文章平均每篇每天 %.2f 次瀏覽，是全站平均（%.2f 次）的 %.1f 倍。"
                        .formatted(g.posts(), g.dailyVisits(), average, g.dailyVisits() / average),
                    "下一篇優先從這個%s找題目，下面是目前表現最好的幾篇。".formatted(kind), examples);
            });
    }

    private void refresh() {
        var mature = posts.stream().filter(this::mature).toList();
        double average = Analyzer.dailyVisits(mature, now);
        var old = mature.stream()
            .filter(p -> p.publishTime() != null && days(p.publishTime()) > 365)
            .filter(p -> p.modifyTime() == null || days(p.modifyTime()) > 90)
            .filter(p -> average > 0 && Analyzer.dailyVisits(p, now) >= average)
            .sorted(Comparator.comparingDouble((Site.Post p) -> Analyzer.dailyVisits(p, now))
                .reversed()).limit(MAX_POSTS).toList();
        if (!old.isEmpty()) {
            add(REFRESH, Priority.HIGH, "%d 篇舊文仍有人看，值得更新".formatted(old.size()),
                "發布超過一年、90 天內沒有修改，瀏覽仍高於全站平均。",
                "確認價格、版本、連結與截圖是否過期，並在開頭標示更新日期。",
                old.stream().map(p -> ref(p, date(p.publishTime()) + " 發布，" + daily(p)))
                    .toList());
        }
    }

    private void timing() {
        int total = 0;
        var byHour = new int[24];
        var byDay = new int[7];
        for (int d = 0; d < 7; d++) {
            for (int h = 0; h < 24; h++) {
                int count = report.hours()[d][h];
                total += count;
                byHour[h] += count;
                byDay[d] += count;
            }
        }
        int covered = Math.min(report.days(), report.trackedDays());
        if (covered < 14 || total < 200) {
            pending.add("發文時間：需要 14 天且 200 次以上的瀏覽，目前 %d 天、%,d 次。"
                .formatted(covered, total));
            return;
        }
        int hour = 0;
        for (int h = 0; h < 24; h++) {
            if (window(byHour, h) > window(byHour, hour)) {
                hour = h;
            }
        }
        int day = 0;
        for (int d = 1; d < 7; d++) {
            if (byDay[d] > byDay[day]) {
                day = d;
            }
        }
        int publish = (hour + 23) % 24;
        add(TIMING, Priority.MEDIUM, "建議在星期%s %02d:00 前後發文".formatted(WEEKDAYS[day], publish),
            "讀者最常在 %02d:00–%02d:00 閱讀（佔 %s），星期%s瀏覽最多（佔 %s）。".formatted(hour,
                (hour + 3) % 24, percent(window(byHour, hour) / (double) total), WEEKDAYS[day],
                percent(byDay[day] / (double) total)),
            "在高峰前一小時發布，再分享到社群，讓文章趕上讀者上線的時間。", List.of());
    }

    /** 從 h 點開始連續三小時的瀏覽。 */
    private static int window(int[] byHour, int h) {
        return byHour[h] + byHour[(h + 1) % 24] + byHour[(h + 2) % 24];
    }

    private void titles() {
        var byVisits = posts.stream().sorted(Comparator.comparingInt(Site.Post::visits).reversed())
            .toList();
        var tooLong = byVisits.stream().filter(p -> DraftChecker.width(p.title()) > 32).toList();
        if (!tooLong.isEmpty()) {
            add(SEO, Priority.MEDIUM, "%d 篇標題太長，搜尋結果可能顯示不完整".formatted(tooLong.size()),
                "搜尋結果大約只顯示前 30 個中文字。以下依瀏覽次數列出最值得先改的文章。",
                "把關鍵字和重點移到前半段，副標題可以移到摘要。",
                tooLong.stream().limit(MAX_POSTS).map(p -> ref(p,
                    "約 %d 字".formatted(Math.round(DraftChecker.width(p.title()))))).toList());
        }
        var noExcerpt = byVisits.stream()
            .filter(p -> p.autoExcerpt() || p.excerpt() == null || p.excerpt().isBlank()).toList();
        if (!noExcerpt.isEmpty()) {
            add(SEO, Priority.MEDIUM, "%d 篇沒有自訂摘要".formatted(noExcerpt.size()),
                "沒有自訂摘要時，搜尋與社群分享會擷取內文開頭。",
                "從瀏覽多的文章開始，補上 40–120 字的摘要，說清楚讀者能得到什麼。",
                noExcerpt.stream().limit(MAX_POSTS).map(p -> ref(p, p.visits() + " 次累計瀏覽"))
                    .toList());
        }
        var untagged = byVisits.stream()
            .filter(p -> p.categories().isEmpty() || p.tags().isEmpty()).toList();
        if (!untagged.isEmpty()) {
            add(SEO, Priority.LOW, "%d 篇缺少分類或標籤".formatted(untagged.size()),
                "沒有分類或標籤的文章，讀者不容易從站內找到。", "補上最貼近的一個分類與標籤。",
                untagged.stream().limit(MAX_POSTS).map(p -> ref(p,
                    p.categories().isEmpty() ? "缺少分類" : "缺少標籤")).toList());
        }
    }

    private void reading() {
        var read = report.posts().stream().filter(p -> p.views() >= 20).toList();
        if (read.isEmpty()) {
            pending.add("讀完率：需要單篇 20 次以上的閱讀紀錄，才能判斷哪些文章讀到一半就離開。");
            return;
        }
        var low = read.stream().filter(p -> p.finishRate() < 0.25)
            .sorted(Comparator.comparingInt(Report.PostStat::views).reversed())
            .limit(MAX_POSTS).toList();
        if (!low.isEmpty()) {
            add(ENGAGEMENT, Priority.HIGH, "%d 篇文章多數讀者沒有讀完".formatted(low.size()),
                "單篇至少 20 次瀏覽，但讀完率低於 25%。",
                "把答案移到開頭，拆開長段落，並加上小標題或目錄。",
                low.stream().map(p -> new PostRef(p.name(), p.title(), p.permalink(),
                    p.views() + " 次瀏覽，讀完率 " + percent(p.finishRate()))).toList());
        }
        double average = read.stream().mapToInt(Report.PostStat::views).average().orElse(0);
        var hidden = read.stream().filter(p -> p.finishRate() >= 0.6 && p.views() < average)
            .limit(5).toList();
        if (!hidden.isEmpty()) {
            add(ENGAGEMENT, Priority.MEDIUM, "%d 篇好文章還沒被看見".formatted(hidden.size()),
                "讀完率在 60% 以上，但瀏覽低於平均。",
                "從熱門文章連過去，或重新分享到社群。",
                hidden.stream().map(p -> new PostRef(p.name(), p.title(), p.permalink(),
                    p.views() + " 次瀏覽，讀完率 " + percent(p.finishRate()))).toList());
        }
    }

    private void interaction() {
        int visits = report.overview().totalVisits();
        long comments = site.comments().size();
        int upvotes = posts.stream().mapToInt(Site.Post::upvotes).sum();
        if (visits >= 500 && (comments + upvotes) / (double) visits < 0.002) {
            add(ENGAGEMENT, Priority.MEDIUM, "讀者很少留言或按讚",
                "累計 %,d 次瀏覽，共 %d 則留言、%d 個讚。".formatted(visits, comments, upvotes),
                "在文章結尾問一個具體的問題，例如「你用的是哪一種方法？」，並先確認訪客不登入也能留言。",
                List.of());
        }
    }

    private void sources() {
        int total = report.sources().stream().mapToInt(Report.Count::count).sum();
        if (total < 100) {
            pending.add("來源分析：需要 100 次以上的造訪，目前 %d 次。".formatted(total));
            return;
        }
        var known = report.sources().stream()
            .filter(s -> !s.name().equals(Sources.DIRECT)).toList();
        if (!known.isEmpty() && known.getFirst().count() > total * 0.6) {
            var top = known.getFirst();
            add(GROWTH, Priority.MEDIUM, "流量太集中在 " + top.name(),
                "%s 的造訪來自 %s。".formatted(percent(top.count() / (double) total), top.name()),
                "只靠單一來源風險較高，可以再經營一個社群，或鼓勵讀者訂閱 RSS。", List.of());
        }
    }

    private void add(String type, Priority priority, String title, String evidence, String action,
        List<PostRef> refs) {
        items.add(new Advice(type, priority, title, evidence, action, refs));
    }

    private boolean mature(Site.Post p) {
        return Analyzer.ageDays(p, now) >= Analyzer.NEW_POST_DAYS;
    }

    private long days(Instant time) {
        return ChronoUnit.DAYS.between(time, now);
    }

    private String daily(Site.Post p) {
        return "平均每天 %.2f 次瀏覽".formatted(Analyzer.dailyVisits(p, now));
    }

    private static PostRef ref(Site.Post p, String note) {
        return new PostRef(p.name(), p.title(), p.permalink(), note);
    }

    private static String date(Instant time) {
        return time.atZone(EventStore.ZONE).toLocalDate().toString();
    }

    private static String percent(double value) {
        return Math.round(value * 100) + "%";
    }
}
