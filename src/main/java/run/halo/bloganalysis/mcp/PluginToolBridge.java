package run.halo.bloganalysis.mcp;

import java.util.Map;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 呼叫其他外掛提供的 MCP 工具。
 *
 * <p>這個介面刻意不使用 MCP Server 的類別：沒有安裝 MCP Server 時，其他元件仍可正常載入。
 */
public interface PluginToolBridge {

    /** {@code protocolName} 為 AI 看到的完整名稱，例如 {@code taiwanization__convert_text}。 */
    record Tool(String plugin, String name, String protocolName, String title, String description,
                boolean readOnly, Map<String, Object> inputSchema) {
    }

    Flux<Tool> tools();

    /** 以目前登入者的身分呼叫唯讀工具。工具不存在時回傳空值，工具失敗時回傳錯誤。 */
    Mono<Map<String, Object>> call(String protocolName, Map<String, Object> arguments);
}
