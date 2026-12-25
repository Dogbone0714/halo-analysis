package run.halo.bloganalysis.analytics;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import run.halo.bloganalysis.analytics.Report.Count;
import run.halo.bloganalysis.analytics.Report.Metric;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.store.EventStore.Snapshot;
import run.halo.bloganalysis.store.Interaction;
import run.halo.bloganalysis.store.PageView;
import run.halo.bloganalysis.track.Sources;

/** 把瀏覽紀錄與文章資料算成報表。沒有副作用，方便測試。 */
public final class Analyzer {

    static final long SESSION_GAP = Duration.ofMinutes(30).toMillis();
    /** 發布未滿這個天數的文章，累計瀏覽還不足以和舊文比較。 */
    static final int NEW_POST_DAYS = 14;
    /** 自己收集的資料達到這個天數後，金字塔改用期間瀏覽。 */
    static final int MIN_TRACKED_DAYS = 30;

    private Analyzer() {
    }

    /** 一次造訪：同一位訪客連續的瀏覽，間隔不超過 30 分鐘。 */
    record Session(List<PageView> views, boolean interacted) {

        String source() {
            var first = views.getFirst().source();
            // 隔了 30 分鐘才從站內點下一頁，看不出最初來源
            return Sources.INTERNAL.equals(first) ? Sources.DIRECT : first;
        }

        long postsRead() {
            return views.stream().map(PageView::post).filter(p -> p != null).distinct().count();
        }

        boolean any(Predicate<PageView> test) {
            return views.stream().anyMatch(v -> v.post() != null && test.test(v));
        }
    }

    public static Report report(Snapshot data, Site site, int days, Instant now) {
        var zone = EventStore.ZONE;
        var today = LocalDate.ofInstant(now, zone);
        var firstDay = today.minusDays(days - 1L);
        long from = millis(firstDay);
        long to = now.toEpochMilli();
        long shift = Duration.ofDays(days).toMillis();

        var all = data.views().stream().sorted(Comparator.comparingLong(PageView::time)).toList();
        Long tracking = all.isEmpty() ? null : all.getFirst().time();
        var trackingDay = tracking == null ? null
            : LocalDate.ofInstant(Instant.ofEpochMilli(tracking), zone);
        int trackedDays = trackingDay == null ? 0
            : (int) ChronoUnit.DAYS.between(trackingDay, today) + 1;
        boolean comparable = trackingDay != null && !trackingDay.isAfter(firstDay.minusDays(days));

        var current = period(all, data.interactions(), from, to);
        var previous = period(all, data.interactions(), from - shift, to - shift);
        var pub = site.publicPosts();

        var firstSeen = new HashMap<String, Long>();
        all.forEach(v -> firstSeen.putIfAbsent(v.visitor(), v.time()));
        var visitors = visitors(current.views());
        int fresh = (int) visitors.stream().filter(v -> firstSeen.get(v) >= from).count();

        var overview = new Report.Overview(
            metric(current, previous, comparable, p -> p.views().size()),
            metric(current, previous, comparable, p -> visitors(p.views()).size()),
            metric(current, previous, comparable, p -> p.sessions().size()),
            new Metric(comments(site, from, to), (double) comments(site, from - shift, to - shift)),
            metric(current, previous, comparable, p -> p.interactions().stream()
                .filter(i -> i.type().equals("upvote")).count()),
            metric(current, previous, comparable, p ->
                ratio(p.views().size(), p.sessions().size())),
            metric(current, previous, comparable, p -> finishRate(postViews(p.views()))),
            metric(current, previous, comparable, p -> averageSeconds(p.views())),
            fresh, visitors.size() - fresh,
            pub.stream().mapToInt(Site.Post::visits).sum(), pub.size(),
            (int) site.posts().stream().filter(Site.Post::scheduled).count());

        var viewsByPost = current.views().stream().filter(v -> v.post() != null)
            .collect(Collectors.groupingBy(PageView::post));
        return new Report(days, firstDay.toString(), today.toString(),
            trackingDay == null ? null : trackingDay.toString(), trackedDays, overview,
            days == 1 ? hourly(current.views(), now) : daily(current.views(), firstDay, today),
            months(pub, today), funnel(current.sessions()),
            pyramid(pub, viewsByPost, trackedDays, days, now),
            posts(pub, viewsByPost, current.interactions(), site, from, to),
            groups(pub, Site.Post::categories, viewsByPost, now),
            groups(pub, Site.Post::tags, viewsByPost, now),
            counts(current.sessions(), Session::source),
            visitorCounts(current.views(), PageView::device),
            visitorCounts(current.views(), PageView::browser),
            visitorCounts(current.views(), PageView::os),
            visitorCounts(current.views(), PageView::country), hours(current.views()));
    }

    private record Period(List<PageView> views, List<Interaction> interactions,
                          List<Session> sessions) {
    }

    private static Period period(List<PageView> all, List<Interaction> interactions, long from,
        long to) {
        var views = all.stream().filter(v -> v.time() >= from && v.time() <= to).toList();
        var actions = interactions.stream().filter(i -> i.time() >= from && i.time() <= to)
            .toList();
        return new Period(views, actions, sessions(views, actions));
    }

    static List<Session> sessions(List<PageView> sorted, List<Interaction> interactions) {
        var actions = interactions.stream().collect(Collectors.groupingBy(Interaction::visitor));
        var byVisitor = sorted.stream().collect(
            Collectors.groupingBy(PageView::visitor, LinkedHashMap::new, Collectors.toList()));
        var result = new ArrayList<Session>();
        byVisitor.forEach((visitor, views) -> {
            var mine = actions.getOrDefault(visitor, List.of());
            int start = 0;
            for (int i = 1; i <= views.size(); i++) {
                if (i < views.size() && views.get(i).time() - lastActive(views.get(i - 1))
                    <= SESSION_GAP) {
                    continue;
                }
                var part = views.subList(start, i);
                long begin = part.getFirst().time();
                long end = lastActive(part.getLast()) + SESSION_GAP;
                long next = i < views.size() ? views.get(i).time() : Long.MAX_VALUE;
                result.add(new Session(part, mine.stream().anyMatch(
                    a -> a.time() >= begin && a.time() <= end && a.time() < next)));
                start = i;
            }
        });
        return result;
    }

    private static long lastActive(PageView v) {
        return v.time() + v.seconds() * 1000L;
    }

    static List<Report.Stage> funnel(List<Session> sessions) {
        var read = sessions.stream().filter(s -> s.any(v -> true)).toList();
        var half = read.stream().filter(s -> s.any(v -> v.depth() >= 50)).toList();
        var finished = half.stream().filter(s -> s.any(PageView::finished)).toList();
        var next = finished.stream().filter(s -> s.interacted() || s.postsRead() >= 2).toList();
        return List.of(
            new Report.Stage("進站", "造訪次數", sessions.size()),
            new Report.Stage("點開文章", "至少打開一篇文章", read.size()),
            new Report.Stage("讀到一半", "至少一篇讀到 50%", half.size()),
            new Report.Stage("讀完", "看到文章結尾，且停留 10 秒以上", finished.size()),
            new Report.Stage("繼續看或互動", "讀完後還看了其他文章，或按讚、留言", next.size()));
    }

    static Report.Pyramid pyramid(List<Site.Post> posts, Map<String, List<PageView>> views,
        int trackedDays, int days, Instant now) {
        boolean tracked = trackedDays >= MIN_TRACKED_DAYS && days >= MIN_TRACKED_DAYS;
        var mature = posts.stream().filter(p -> ageDays(p, now) >= NEW_POST_DAYS).toList();
        var ranked = mature.stream()
            .map(p -> new Report.TierPost(p.name(), p.title(), p.permalink(),
                tracked ? views.getOrDefault(p.name(), List.of()).size() : p.visits()))
            .sorted(Comparator.comparingInt(Report.TierPost::views).reversed()).toList();
        int total = ranked.stream().mapToInt(Report.TierPost::views).sum();
        int hot = ranked.isEmpty() ? 0 : Math.max(1, Math.round(ranked.size() * 0.1f));
        int steady = Math.min(ranked.size(), hot + Math.round(ranked.size() * 0.3f));
        return new Report.Pyramid(
            tracked ? "近 " + days + " 天瀏覽" : "Halo 累計瀏覽",
            List.of(tier("爆紅", "瀏覽最高的 10%", ranked.subList(0, hot), total),
                tier("穩定", "接下來的 30%", ranked.subList(hot, steady), total),
                tier("待加強", "其餘 60%", ranked.subList(steady, ranked.size()), total)),
            posts.size() - mature.size());
    }

    private static Report.Tier tier(String name, String description, List<Report.TierPost> items,
        int total) {
        int views = items.stream().mapToInt(Report.TierPost::views).sum();
        return new Report.Tier(name, description, items.size(), views, ratio(views, total), items);
    }

    private static List<Report.PostStat> posts(List<Site.Post> posts,
        Map<String, List<PageView>> views, List<Interaction> interactions, Site site, long from,
        long to) {
        return posts.stream().map(p -> {
            var mine = views.getOrDefault(p.name(), List.of());
            return new Report.PostStat(p.name(), p.title(), p.permalink(),
                p.publishTime() == null ? null : p.publishTime().toString(), p.categories(),
                mine.size(), visitors(mine).size(), mine.isEmpty() ? null : finishRate(mine),
                (int) Math.round(averageSeconds(mine)),
                (int) site.comments().stream().filter(c -> p.name().equals(c.post())
                    && within(c.time(), from, to)).count(),
                (int) interactions.stream().filter(i -> i.type().equals("upvote")
                    && p.name().equals(i.post())).count(), p.visits());
        }).sorted(Comparator.comparingInt(Report.PostStat::views)
            .thenComparingInt(Report.PostStat::totalVisits).reversed()).toList();
    }

    static List<Report.Group> groups(List<Site.Post> posts,
        Function<Site.Post, List<String>> names, Map<String, List<PageView>> views, Instant now) {
        var byName = new LinkedHashMap<String, List<Site.Post>>();
        posts.forEach(p -> names.apply(p)
            .forEach(n -> byName.computeIfAbsent(n, k -> new ArrayList<>()).add(p)));
        return byName.entrySet().stream()
            .map(e -> new Report.Group(e.getKey(), e.getValue().size(),
                e.getValue().stream()
                    .mapToInt(p -> views.getOrDefault(p.name(), List.of()).size()).sum(),
                e.getValue().stream().mapToInt(Site.Post::visits).sum(),
                dailyVisits(e.getValue(), now)))
            .sorted(Comparator.comparingInt(Report.Group::totalVisits).reversed()).toList();
    }

    /** 平均每篇每天的累計瀏覽；新文章的首日流量會失真，不列入。 */
    static double dailyVisits(Collection<Site.Post> posts, Instant now) {
        return posts.stream().filter(p -> ageDays(p, now) >= NEW_POST_DAYS)
            .mapToDouble(p -> dailyVisits(p, now)).average().orElse(0);
    }

    static double dailyVisits(Site.Post post, Instant now) {
        return post.visits() / Math.max(1.0, ageDays(post, now));
    }

    /** 開始累計瀏覽至今的天數。 */
    static long ageDays(Site.Post post, Instant now) {
        return post.since() == null ? 0 : ChronoUnit.DAYS.between(post.since(), now);
    }

    private static List<Report.TrendPoint> daily(List<PageView> views, LocalDate first,
        LocalDate last) {
        var byDay = views.stream().collect(Collectors.groupingBy(
            v -> LocalDate.ofInstant(Instant.ofEpochMilli(v.time()), EventStore.ZONE)));
        var result = new ArrayList<Report.TrendPoint>();
        int sum = 0;
        for (var d = first; !d.isAfter(last); d = d.plusDays(1)) {
            var mine = byDay.getOrDefault(d, List.of());
            sum += mine.size();
            result.add(new Report.TrendPoint(d.toString(), mine.size(), visitors(mine).size(),
                sum));
        }
        return result;
    }

    private static List<Report.TrendPoint> hourly(List<PageView> views, Instant now) {
        var byHour = views.stream().collect(Collectors.groupingBy(
            v -> Instant.ofEpochMilli(v.time()).atZone(EventStore.ZONE).getHour()));
        var result = new ArrayList<Report.TrendPoint>();
        int sum = 0;
        for (int h = 0; h <= now.atZone(EventStore.ZONE).getHour(); h++) {
            var mine = byHour.getOrDefault(h, List.of());
            sum += mine.size();
            result.add(new Report.TrendPoint("%02d".formatted(h), mine.size(),
                visitors(mine).size(), sum));
        }
        return result;
    }

    static List<Report.MonthPoint> months(List<Site.Post> posts, LocalDate today) {
        var byMonth = posts.stream().filter(p -> p.publishTime() != null)
            .collect(Collectors.groupingBy(
                p -> YearMonth.from(p.publishTime().atZone(EventStore.ZONE)),
                Collectors.counting()));
        var result = new ArrayList<Report.MonthPoint>();
        if (byMonth.isEmpty()) {
            return result;
        }
        int sum = 0;
        var last = YearMonth.from(today);
        for (var m = byMonth.keySet().stream().min(Comparator.naturalOrder()).get();
             !m.isAfter(last); m = m.plusMonths(1)) {
            int count = byMonth.getOrDefault(m, 0L).intValue();
            sum += count;
            result.add(new Report.MonthPoint(m.toString(), count, sum));
        }
        return result;
    }

    /** 星期（0 為星期一）× 小時的瀏覽次數。 */
    static int[][] hours(List<PageView> views) {
        var result = new int[7][24];
        for (var v : views) {
            var t = Instant.ofEpochMilli(v.time()).atZone(EventStore.ZONE);
            result[t.getDayOfWeek().getValue() - 1][t.getHour()]++;
        }
        return result;
    }

    private static List<Count> visitorCounts(List<PageView> views,
        Function<PageView, String> key) {
        var seen = new HashSet<String>();
        return counts(views.stream().filter(v -> key.apply(v) != null)
            .filter(v -> seen.add(v.visitor() + "|" + key.apply(v))).toList(), key);
    }

    private static <T> List<Count> counts(Collection<T> items, Function<T, String> key) {
        return items.stream().collect(Collectors.groupingBy(key, Collectors.counting()))
            .entrySet().stream().map(e -> new Count(e.getKey(), e.getValue().intValue()))
            .sorted(Comparator.comparingInt(Count::count).reversed().thenComparing(Count::name))
            .toList();
    }

    private static Metric metric(Period current, Period previous, boolean comparable,
        Function<Period, Number> value) {
        return new Metric(value.apply(current).doubleValue(),
            comparable ? value.apply(previous).doubleValue() : null);
    }

    private static int comments(Site site, long from, long to) {
        return (int) site.comments().stream().filter(c -> within(c.time(), from, to)).count();
    }

    private static List<PageView> postViews(List<PageView> views) {
        return views.stream().filter(v -> v.post() != null).toList();
    }

    static double finishRate(List<PageView> views) {
        return ratio(views.stream().filter(PageView::finished).count(), views.size());
    }

    private static double averageSeconds(List<PageView> views) {
        return views.stream().mapToInt(PageView::seconds).average().orElse(0);
    }

    static Set<String> visitors(List<PageView> views) {
        return views.stream().map(PageView::visitor).collect(Collectors.toSet());
    }

    private static boolean within(Instant time, long from, long to) {
        long t = time.toEpochMilli();
        return t >= from && t <= to;
    }

    private static double ratio(double part, double whole) {
        return whole == 0 ? 0 : part / whole;
    }

    private static long millis(LocalDate day) {
        return day.atStartOfDay(EventStore.ZONE).toInstant().toEpochMilli();
    }
}
