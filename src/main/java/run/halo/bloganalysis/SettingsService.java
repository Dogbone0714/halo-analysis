package run.halo.bloganalysis;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;

@Component
public class SettingsService {

    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);
    private static final long TTL_MILLIS = 5_000;

    private final ReactiveSettingFetcher fetcher;
    private volatile Settings cached;
    private volatile long expiresAt;

    public SettingsService(ReactiveSettingFetcher fetcher) {
        this.fetcher = fetcher;
    }

    public Mono<Settings> get() {
        var current = cached;
        if (current != null && System.currentTimeMillis() < expiresAt) {
            return Mono.just(current);
        }
        return fetcher.fetch("tracking", Map.class)
            .map(Settings::from)
            .defaultIfEmpty(Settings.DEFAULT)
            .doOnNext(settings -> {
                cached = settings;
                expiresAt = System.currentTimeMillis() + TTL_MILLIS;
            })
            .onErrorResume(e -> {
                log.warn("讀取部落格分析設定失敗：{}", e.getMessage());
                // 沿用上次的設定，避免站長已關閉統計卻因讀取失敗又開始收集
                return current == null ? Mono.empty() : Mono.just(current);
            });
    }
}
