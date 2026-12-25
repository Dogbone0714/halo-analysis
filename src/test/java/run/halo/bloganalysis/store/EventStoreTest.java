package run.halo.bloganalysis.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EventStoreTest {

    static final Instant NOW = Instant.parse("2026-12-25T04:00:00Z");

    @TempDir
    Path dir;

    static PageView view(String id, String visitor, String ip, Instant time) {
        return new PageView(id, time.toEpochMilli(), visitor, ip, "/archives/a", "a", "Google",
            "www.google.com", "手機", "Chrome", "Android", "TW", 0, 0);
    }

    @Test
    void survivesRestartWithProgressMerged() {
        var store = new EventStore(dir);
        store.add(view("p1", "v1", "1.1.1.1", NOW));
        store.engage("p1", 60, 20);
        store.engage("p1", 40, 35);
        store.engage("unknown", 100, 100);
        store.add(new Interaction(NOW.toEpochMilli(), "v1", "1.1.1.1", "upvote", "a"));

        var data = new EventStore(dir).snapshot();
        assertThat(data.views()).singleElement().satisfies(v -> {
            assertThat(v.depth()).isEqualTo(60);
            assertThat(v.seconds()).isEqualTo(35);
        });
        assertThat(data.interactions()).hasSize(1);
        assertThat(dir.resolve("2026-12-25.jsonl")).exists();
    }

    @Test
    void ignoresRepeatedViewAndBrokenLine() throws IOException {
        var store = new EventStore(dir);
        store.add(view("p1", "v1", "1.1.1.1", NOW));
        store.add(view("p1", "v2", "2.2.2.2", NOW));
        Files.writeString(dir.resolve("2026-12-25.jsonl"), "{\"view\":{\"id\":\"x",
            StandardOpenOption.APPEND);
        assertThat(new EventStore(dir).snapshot().views()).extracting(PageView::visitor)
            .containsExactly("v1");
    }

    @Test
    void exclusionAppliesToHistoryAndCanBeReverted() {
        var store = new EventStore(dir);
        store.add(view("p1", "v1", "1.1.1.1", NOW));
        store.add(view("p2", "v2", "2.2.2.2", NOW));
        store.exclude("v1", null);
        store.exclude(null, "2.2.2.0/24");
        assertThat(new EventStore(dir).snapshot().views()).isEmpty();
        store.include("v1", null);
        assertThat(new EventStore(dir).snapshot().views()).extracting(PageView::id)
            .containsExactly("p1");
    }

    @Test
    void purgesOldIpsButKeepsViewsAndExclusions() throws IOException {
        var store = new EventStore(dir);
        var old = NOW.minus(Duration.ofDays(200));
        store.add(view("old", "v1", "1.1.1.1", old));
        store.add(view("mine", "v2", "9.9.9.9", old));
        store.add(view("new", "v1", "1.1.1.1", NOW));
        store.exclude(null, "9.9.9.9");
        store.purgeIps(0, NOW);
        assertThat(store.snapshot().views()).allMatch(v -> v.ip() != null);

        store.purgeIps(180, NOW);
        var data = new EventStore(dir).snapshot();
        assertThat(data.views()).extracting(PageView::id).containsExactly("old", "new");
        assertThat(data.views()).extracting(PageView::ip).containsExactly(null, "1.1.1.1");
        try (var files = Files.list(dir)) {
            for (var f : files.filter(f -> f.toString().contains("2026-06")).toList()) {
                assertThat(Files.readString(f)).doesNotContain("1.1.1.1", "9.9.9.9");
            }
        }
    }
}
