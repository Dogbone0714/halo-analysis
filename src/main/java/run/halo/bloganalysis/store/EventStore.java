package run.halo.bloganalysis.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import run.halo.app.infra.BackupRootGetter;
import tools.jackson.databind.json.JsonMapper;

/**
 * 以每天一個 JSONL 檔儲存瀏覽紀錄，並在記憶體保留一份供查詢。
 *
 * <p>放在 Halo 工作目錄下，因此會包含在 Halo 備份中。所有方法都會做檔案存取或等待鎖，
 * 必須在可阻塞的執行緒呼叫。
 */
@Component
public class EventStore {

    /** 全站以台灣時間切換日期。 */
    public static final ZoneId ZONE = ZoneId.of("Asia/Taipei");

    private static final Logger log = LoggerFactory.getLogger(EventStore.class);
    private static final JsonMapper JSON = JsonMapper.shared();

    private final Path dir;
    private final Map<String, PageView> views = new LinkedHashMap<>();
    private final List<Interaction> interactions = new ArrayList<>();
    private Exclusions exclusions = Exclusions.NONE;
    private boolean loaded;
    private LocalDate ipsPurgedOn;

    /** 檔案中的一行，三個欄位只會有一個有值。 */
    record Line(PageView view, Engagement engage, Interaction interaction) {
    }

    record Engagement(String id, int depth, int seconds) {
    }

    /** 已套用排除名單的資料快照。 */
    public record Snapshot(List<PageView> views, List<Interaction> interactions,
                           Exclusions exclusions) {
    }

    @Autowired
    public EventStore(BackupRootGetter backupRoot) {
        // 備份目錄固定為 <工作目錄>/backups
        this(backupRoot.get().toAbsolutePath().resolveSibling("blog-analysis"));
    }

    EventStore(Path dir) {
        this.dir = dir;
    }

    public synchronized void add(PageView view) {
        load();
        if (views.containsKey(view.id())) {
            return;
        }
        append(view.time(), new Line(view, null, null));
        views.put(view.id(), view);
    }

    /** 更新閱讀深度與停留時間；沒有進展或找不到瀏覽時不做任何事。 */
    public synchronized void engage(String id, int depth, int seconds) {
        load();
        var view = views.get(id);
        if (view == null) {
            return;
        }
        var updated = view.engaged(depth, seconds);
        if (updated.equals(view)) {
            return;
        }
        // 寫進瀏覽當天的檔案，讓同一次瀏覽的資料都在同一個檔案
        append(view.time(), new Line(null,
            new Engagement(id, updated.depth(), updated.seconds()), null));
        views.put(id, updated);
    }

    public synchronized void add(Interaction interaction) {
        load();
        append(interaction.time(), new Line(null, null, interaction));
        interactions.add(interaction);
    }

    public synchronized Snapshot snapshot() {
        load();
        return new Snapshot(
            views.values().stream()
                .filter(v -> !exclusions.matches(v.visitor(), v.ip())).toList(),
            interactions.stream()
                .filter(i -> !exclusions.matches(i.visitor(), i.ip())).toList(),
            exclusions);
    }

    public synchronized Exclusions exclusions() {
        load();
        return exclusions;
    }

    public synchronized void exclude(String visitor, String ip) {
        load();
        saveExclusions(exclusions.with(visitor, ip));
    }

    public synchronized void include(String visitor, String ip) {
        load();
        saveExclusions(exclusions.without(visitor, ip));
    }

    /** 清除超過保留天數的 IP，每天最多執行一次。{@code days} 為 0 表示永久保留。 */
    public synchronized void purgeIps(int days, Instant now) {
        var today = LocalDate.ofInstant(now, ZONE);
        if (days <= 0 || today.equals(ipsPurgedOn)) {
            return;
        }
        load();
        long cutoff = today.minusDays(days).atStartOfDay(ZONE).toInstant().toEpochMilli();
        var dirty = new java.util.TreeSet<LocalDate>();
        views.replaceAll((id, v) -> {
            if (v.time() >= cutoff || v.ip() == null) {
                return v;
            }
            // IP 清除後就無法再用 IP 名單比對，先把已排除的訪客固定下來
            if (exclusions.matchesIp(v.ip())) {
                exclusions = exclusions.with(v.visitor(), null);
            }
            dirty.add(day(v.time()));
            return v.withoutIp();
        });
        interactions.replaceAll(i -> {
            if (i.time() >= cutoff || i.ip() == null) {
                return i;
            }
            if (exclusions.matchesIp(i.ip())) {
                exclusions = exclusions.with(i.visitor(), null);
            }
            dirty.add(day(i.time()));
            return new Interaction(i.time(), i.visitor(), null, i.type(), i.post());
        });
        if (!dirty.isEmpty()) {
            saveExclusions(exclusions);
            dirty.forEach(this::rewrite);
            log.info("已清除 {} 天份超過保留期限的 IP", dirty.size());
        }
        ipsPurgedOn = today;
    }

    private void rewrite(LocalDate day) {
        var sb = new StringBuilder();
        views.values().stream().filter(v -> day(v.time()).equals(day))
            .forEach(v -> sb.append(json(new Line(v, null, null))));
        interactions.stream().filter(i -> day(i.time()).equals(day))
            .forEach(i -> sb.append(json(new Line(null, null, i))));
        replace(file(day), sb.toString());
    }

    private void saveExclusions(Exclusions updated) {
        replace(dir.resolve("exclusions.json"), JSON.writeValueAsString(updated));
        exclusions = updated;
    }

    /** 先寫暫存檔再取代，避免中途失敗留下半個檔案。 */
    private void replace(Path target, String content) {
        try {
            Files.createDirectories(dir);
            var tmp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.writeString(tmp, content);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void append(long time, Line line) {
        try {
            Files.createDirectories(dir);
            Files.writeString(file(day(time)), json(line), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void load() {
        if (loaded) {
            return;
        }
        views.clear();
        interactions.clear();
        try {
            if (Files.isDirectory(dir)) {
                var excluded = dir.resolve("exclusions.json");
                if (Files.exists(excluded)) {
                    exclusions = JSON.readValue(Files.readString(excluded), Exclusions.class);
                }
                List<Path> files;
                try (var list = Files.list(dir)) {
                    files = list.filter(f -> f.getFileName().toString().endsWith(".jsonl"))
                        .sorted().toList();
                }
                for (var f : files) {
                    try (var lines = Files.lines(f)) {
                        lines.forEach(line -> read(f, line));
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        loaded = true;
    }

    private void read(Path file, String text) {
        if (text.isBlank()) {
            return;
        }
        Line line;
        try {
            line = JSON.readValue(text, Line.class);
        } catch (RuntimeException e) {
            // 主機斷電可能留下半行，略過該行即可
            log.warn("略過 {} 中無法讀取的一行", file.getFileName());
            return;
        }
        if (line.view() != null) {
            views.put(line.view().id(), line.view());
        } else if (line.engage() != null) {
            var e = line.engage();
            views.computeIfPresent(e.id(), (id, v) -> v.engaged(e.depth(), e.seconds()));
        } else if (line.interaction() != null) {
            interactions.add(line.interaction());
        }
    }

    private Path file(LocalDate day) {
        return dir.resolve(day + ".jsonl");
    }

    private static LocalDate day(long time) {
        return LocalDate.ofInstant(Instant.ofEpochMilli(time), ZONE);
    }

    private static String json(Line line) {
        return JSON.writeValueAsString(line) + "\n";
    }
}
