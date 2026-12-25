package run.halo.bloganalysis.analytics;

import java.util.List;

/** 一段期間的分析報表。 */
public record Report(int days, String from, String to, String trackingSince, int trackedDays,
                     Overview overview, List<TrendPoint> trend, List<MonthPoint> months,
                     List<Stage> funnel, Pyramid pyramid, List<PostStat> posts,
                     List<Group> categories, List<Group> tags, List<Count> sources,
                     List<Count> devices, List<Count> browsers, List<Count> systems,
                     List<Count> countries, int[][] hours) {

    /** {@code previous} 為 null 表示前期還沒有完整資料，無法比較。 */
    public record Metric(double value, Double previous) {
    }

    public record Overview(Metric views, Metric visitors, Metric sessions, Metric comments,
                           Metric upvotes, Metric viewsPerSession, Metric finishRate,
                           Metric averageSeconds, int newVisitors, int returningVisitors,
                           int totalVisits, int totalPosts, int scheduledPosts) {
    }

    /** {@code date} 為日期；只看一天時為小時（00–23）。 */
    public record TrendPoint(String date, int views, int visitors, int cumulativeViews) {
    }

    public record MonthPoint(String month, int posts, int cumulativePosts) {
    }

    public record Stage(String name, String description, int count) {
    }

    /** {@code metric} 說明分層依據。 */
    public record Pyramid(String metric, List<Tier> tiers, int tooNew) {
    }

    public record Tier(String name, String description, int posts, int views, double share,
                       List<TierPost> items) {
    }

    public record TierPost(String name, String title, String permalink, int views) {
    }

    /** {@code finishRate} 為 null 表示期間內沒有閱讀紀錄。 */
    public record PostStat(String name, String title, String permalink, String publishTime,
                           List<String> categories, int views, int visitors, Double finishRate,
                           int averageSeconds, int comments, int upvotes, int totalVisits) {
    }

    /** {@code dailyVisits} 為每篇文章平均每天的累計瀏覽，讓新舊文章可以比較。 */
    public record Group(String name, int posts, int views, int totalVisits, double dailyVisits) {
    }

    public record Count(String name, int count) {
    }
}
