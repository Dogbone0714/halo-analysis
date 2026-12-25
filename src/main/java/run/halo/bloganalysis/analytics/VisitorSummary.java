package run.halo.bloganalysis.analytics;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import run.halo.bloganalysis.store.PageView;

/** 一位訪客的紀錄。含有 IP，只能提供給超級管理員。 */
public record VisitorSummary(String visitor, String ip, String country, String device,
                             String browser, String os, String source, int views, int sessions,
                             long firstSeen, long lastSeen, String lastPath) {

    public static List<VisitorSummary> list(List<PageView> views, String keyword) {
        return views.stream().collect(Collectors.groupingBy(PageView::visitor)).values().stream()
            .map(VisitorSummary::of)
            .filter(v -> keyword == null || keyword.isBlank()
                || Objects.requireNonNullElse(v.ip(), "").contains(keyword.strip())
                || v.visitor().startsWith(keyword.strip()))
            .sorted(Comparator.comparingLong(VisitorSummary::lastSeen).reversed()).toList();
    }

    private static VisitorSummary of(List<PageView> views) {
        var sorted = views.stream().sorted(Comparator.comparingLong(PageView::time)).toList();
        var last = sorted.getLast();
        return new VisitorSummary(last.visitor(), last.ip(), last.country(), last.device(),
            last.browser(), last.os(), sorted.getFirst().source(), sorted.size(),
            Analyzer.sessions(sorted, List.of()).size(), sorted.getFirst().time(), last.time(),
            last.path());
    }
}
