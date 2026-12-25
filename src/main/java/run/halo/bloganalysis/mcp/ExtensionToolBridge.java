package run.halo.bloganalysis.mcp;

import java.time.Duration;
import java.util.Map;
import org.pf4j.PluginManager;
import org.pf4j.PluginWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolProvider;
import tools.jackson.databind.json.JsonMapper;

/** 透過 Halo 擴充點找到其他外掛的 {@link McpToolProvider} 並直接呼叫。由 {@link McpToolConfiguration} 註冊。 */
class ExtensionToolBridge implements PluginToolBridge {

    private static final Logger log = LoggerFactory.getLogger(ExtensionToolBridge.class);
    private static final Duration LIST_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(15);

    private final ExtensionGetter extensionGetter;
    private final PluginManager pluginManager;

    private record Entry(Tool tool, McpToolDefinition definition) {
    }

    ExtensionToolBridge(ExtensionGetter extensionGetter, PluginWrapper self) {
        this.extensionGetter = extensionGetter;
        this.pluginManager = self.getPluginManager();
    }

    @Override
    public Flux<Tool> tools() {
        return entries().map(Entry::tool);
    }

    @Override
    public Mono<Map<String, Object>> call(String protocolName, Map<String, Object> arguments) {
        return entries().filter(e -> e.tool().protocolName().equals(protocolName)).next()
            .flatMap(e -> {
                if (!e.tool().readOnly()) {
                    return Mono.error(new IllegalArgumentException("只能呼叫唯讀工具"));
                }
                var definition = e.definition();
                var invocation = new McpToolInvocation(definition.name(), arguments);
                return Mono.defer(() -> definition.permission().check(invocation))
                    .defaultIfEmpty(false)
                    .flatMap(allowed -> allowed
                        ? Mono.defer(() -> definition.handler().execute(invocation))
                        : Mono.error(new IllegalStateException("目前的帳號沒有使用這個工具的權限")))
                    .timeout(CALL_TIMEOUT)
                    .flatMap(result -> result.error()
                        ? Mono.error(new IllegalStateException(result.textContent()))
                        : Mono.just(plain(result.structuredContent())));
            });
    }

    /** 其他外掛可能直接回傳自己的物件，先轉成一般的 Map 與 List。 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> plain(Map<String, Object> content) {
        return JsonMapper.shared().convertValue(content, Map.class);
    }

    private Flux<Entry> entries() {
        return extensionGetter.getEnabledExtensions(McpToolProvider.class)
            // 自己的工具不列入，避免互相呼叫形成迴圈
            .filter(provider -> !(provider instanceof AnalysisMcpToolProvider))
            .flatMap(provider -> {
                var owner = pluginManager.whichPlugin(AopUtils.getTargetClass(provider));
                if (owner == null) {
                    return Flux.empty();
                }
                return Flux.defer(provider::tools)
                    .subscribeOn(Schedulers.boundedElastic())
                    .collectList()
                    .timeout(LIST_TIMEOUT)
                    .flatMapIterable(list -> list)
                    .map(d -> entry(owner.getPluginId(), d))
                    .onErrorResume(e -> {
                        log.warn("無法取得外掛 {} 的 MCP 工具：{}", owner.getPluginId(), e.toString());
                        return Flux.empty();
                    });
            });
    }

    private static Entry entry(String plugin, McpToolDefinition d) {
        return new Entry(new Tool(plugin, d.name(), plugin + "__" + d.name(), d.displayTitle(),
            d.displayDescription(), d.annotations().readOnlyHint(), d.inputSchema()), d);
    }
}
