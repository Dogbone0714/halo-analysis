package run.halo.bloganalysis.analytics;

import java.util.List;

/** 一項建議。{@code evidence} 說明依據，{@code action} 說明可以怎麼做。 */
public record Advice(String type, Priority priority, String title, String evidence, String action,
                     List<PostRef> posts) {

    public enum Priority {
        HIGH, MEDIUM, LOW
    }

    public record PostRef(String name, String title, String permalink, String note) {
    }

    /** {@code pending} 為目前資料還不足以判斷的項目，{@code linkedPlugins} 為這次用到的其他外掛。 */
    public record Advices(List<Advice> items, List<String> pending, List<String> linkedPlugins) {
    }
}
