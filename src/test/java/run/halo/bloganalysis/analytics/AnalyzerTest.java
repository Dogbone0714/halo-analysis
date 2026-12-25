package run.halo.bloganalysis.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import run.halo.bloganalysis.store.EventStore.Snapshot;
import run.halo.bloganalysis.store.Exclusions;
import run.halo.bloganalysis.store.Interaction;
import run.halo.bloganalysis.store.PageView;

class AnalyzerTest {

    /** 台灣時間 2026-12-25（星期五）12:00。 */
    static final Instant NOW = Instant.parse("2026-12-25T04:00:00Z");
    int ids;

    PageView view(String visitor, String post, Duration ago, int depth, int seconds) {
        return new PageView("id" + ids++, NOW.minus(ago).toEpochMilli(), visitor, "1.1.1.1",
            post == null ? "/" : "/archives/" + post, post, "Google", null, "手機", "Chrome",
            "Android", "TW", depth, seconds);
    }

    static Site.Post post(String name, int ageDays, int visits, String... categories) {
        var time = NOW.minus(Duration.ofDays(ageDays));
        return new Site.Post(name, "文章標題測試 " + name, "/archives/" + name, time, time, time, true,
            false, List.of(categories), List.of("標籤"), visits, 0, 0, "摘要", false, "", "s");
    }

    static Report report(List<PageView> views, List<Interaction> actions, List<Site.Post> posts,
        int days) {
        return Analyzer.report(new Snapshot(views, actions, Exclusions.NONE),
            new Site(posts, List.of()), days, NOW);
    }

    @Test
    void splitsSessionsAfterThirtyIdleMinutes() {
        var views = List.of(view("v", "a", Duration.ofMinutes(120), 0, 1500),
            // 前一頁讀了 25 分鐘，離開後 20 分鐘再點下一頁，仍是同一次造訪
            view("v", "b", Duration.ofMinutes(75), 0, 0),
            view("v", "a", Duration.ofMinutes(40), 0, 0));
        assertThat(Analyzer.sessions(views, List.of())).extracting(s -> s.views().size())
            .containsExactly(2, 1);
    }

    @Test
    void funnelStagesRequireThePreviousStage() {
        var hour = Duration.ofHours(1);
        var views = List.of(
            view("home", null, hour, 100, 60),
            view("open", "a", hour, 10, 5),
            view("skim", "a", hour, 100, 3),
            view("done", "a", hour, 95, 60),
            view("more", "a", hour, 95, 60), view("more", "b", hour.minusMinutes(5), 10, 5),
            view("like", "a", hour, 95, 60));
        var like = new Interaction(NOW.minus(Duration.ofMinutes(50)).toEpochMilli(), "like", null,
            "upvote", "a");
        assertThat(report(views, List.of(like), List.of(), 7).funnel())
            .extracting(Report.Stage::count).containsExactly(6, 5, 4, 3, 2);
    }

    @Test
    void comparesWithPreviousPeriodOnlyWhenFullyTracked() {
        var views = List.of(view("a", "p", Duration.ofDays(8), 0, 0),
            view("a", "p", Duration.ofDays(1), 0, 0), view("b", "p", Duration.ofDays(1), 0, 0));
        assertThat(report(views, List.of(), List.of(), 7).overview().views())
            .isEqualTo(new Report.Metric(2, null));

        var longer = new ArrayList<>(views);
        longer.add(view("a", "p", Duration.ofDays(20), 0, 0));
        var overview = report(longer, List.of(), List.of(), 7).overview();
        assertThat(overview.views()).isEqualTo(new Report.Metric(2, 1.0));
        assertThat(overview.newVisitors()).isEqualTo(1);
        assertThat(overview.returningVisitors()).isEqualTo(1);
    }

    @Test
    void groupsByTaiwanTime() {
        // 台灣時間 12/25 00:30，UTC 仍是 12/24
        var views = List.of(view("a", "p", Duration.ofMinutes(690), 0, 0));
        var r = report(views, List.of(), List.of(), 7);
        assertThat(r.trend()).hasSize(7);
        assertThat(r.trend().getLast()).isEqualTo(new Report.TrendPoint("2026-12-25", 1, 1, 1));
        assertThat(r.hours()[4][0]).isEqualTo(1);
        assertThat(report(views, List.of(), List.of(), 1).trend()).hasSize(13);
    }

    @Test
    void pyramidRanksMaturePosts() {
        var posts = new ArrayList<>(IntStream.range(0, 20)
            .mapToObj(i -> post("p" + i, 60, i)).toList());
        posts.add(post("new", 3, 999));
        var p = report(List.of(), List.of(), posts, 30).pyramid();
        assertThat(p.tiers()).extracting(Report.Tier::posts).containsExactly(2, 6, 12);
        assertThat(p.tiers().getFirst().items()).extracting(Report.TierPost::name)
            .containsExactly("p19", "p18");
        assertThat(p.tiers().stream().mapToDouble(Report.Tier::share).sum()).isBetween(0.999, 1.001);
        assertThat(p.tooNew()).isEqualTo(1);
    }

    @Test
    void worksWithoutAnyData() {
        var r = report(List.of(), List.of(), List.of(), 30);
        assertThat(r.trackingSince()).isNull();
        assertThat(r.trend()).hasSize(30);
        assertThat(r.months()).isEmpty();
        assertThat(Advisor.advise(new Site(List.of(), List.of()), r, NOW).pending()).hasSize(1);
    }

    @Test
    void fillsMonthsWithoutPosts() {
        var r = report(List.of(), List.of(), List.of(post("a", 100, 1), post("b", 1, 1)), 30);
        assertThat(r.months()).extracting(Report.MonthPoint::cumulativePosts)
            .containsExactly(1, 1, 1, 2);
    }

    @Test
    void suggestsStrongCategoryAndOldPosts() {
        var posts = new ArrayList<Site.Post>();
        for (int i = 0; i < 5; i++) {
            posts.add(post("good" + i, 400, 4000, "報稅"));
            posts.add(post("weak" + i, 400, 100, "旅遊"));
        }
        var site = new Site(posts, List.of());
        var advices = Advisor.advise(site, report(List.of(), List.of(), posts, 30), NOW);
        assertThat(advices.items()).extracting(Advice::title)
            .contains("多寫「報稅」分類的文章", "5 篇舊文仍有人看，值得更新", "讀者很少留言或按讚");
        assertThat(advices.items()).allMatch(a -> !a.evidence().isBlank());
        assertThat(advices.pending()).anyMatch(p -> p.startsWith("發文時間"));
    }

    @Test
    void suggestsPublishingBeforePeak() {
        var views = new ArrayList<PageView>();
        for (int day = 0; day < 28; day++) {
            for (int i = 0; i < 10; i++) {
                // 每天台灣時間 21:00
                views.add(view("v" + day + "-" + i, "a", Duration.ofHours(15 + 24L * day), 0, 0));
            }
        }
        var posts = List.of(post("a", 100, 300));
        var advices = Advisor.advise(new Site(posts, List.of()),
            report(views, List.of(), posts, 30), NOW);
        assertThat(advices.items()).filteredOn(a -> a.type().equals(Advisor.TIMING)).singleElement()
            .satisfies(a -> {
                assertThat(a.title()).contains("18:00");
                assertThat(a.evidence()).contains("佔 100%");
            });
    }
}
