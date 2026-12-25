package run.halo.bloganalysis.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.bloganalysis.analytics.AnalysisService;
import run.halo.bloganalysis.analytics.Report;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolException;
import run.halo.mcpserver.api.McpToolInvocation;

class AnalysisMcpToolProviderTest {

    private final AnalysisService analysis = mock(AnalysisService.class);
    private final PluginToolBridge bridge = mock(PluginToolBridge.class);
    private final AnalysisMcpToolProvider provider = new AnalysisMcpToolProvider(analysis, bridge);

    private McpToolDefinition tool(String name) {
        return provider.tools().filter(t -> t.name().equals(name)).blockFirst();
    }

    private Map<String, Object> call(String name, Map<String, Object> args) {
        var result = tool(name).handler().execute(new McpToolInvocation(name, args)).block();
        assertThat(result.error()).isFalse();
        return result.structuredContent();
    }

    @Test
    void everyToolIsReadOnlyAndNeedsAuthentication() {
        var tools = provider.tools().collectList().block();
        assertThat(tools).hasSize(8);
        for (var tool : tools) {
            var invocation = new McpToolInvocation(tool.name(), Map.of());
            assertThat(tool.annotations().readOnlyHint()).as(tool.name()).isTrue();
            assertThat(tool.permission().check(invocation).block()).isFalse();
            assertThat(tool.permission().check(invocation)
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(
                    new TestingAuthenticationToken("admin", null, "ROLE_admin")))
                .block()).isTrue();
        }
    }

    @Test
    void funnelIsReturnedAsPlainMaps() {
        when(analysis.report(7)).thenReturn(Mono.just(new Report(7, "2026-12-19", "2026-12-25",
            "2026-12-01", 25, null, List.of(), List.of(),
            List.of(new Report.Stage("進站", "造訪次數", 10)), null, List.of(), List.of(),
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), new int[7][24])));
        assertThat(call("get_reading_funnel", Map.of("days", 7)))
            .containsEntry("from", "2026-12-19")
            .containsEntry("funnel", List.of(
                Map.of("name", "進站", "description", "造訪次數", "count", 10)));
    }

    @Test
    void linkedToolsUseTheNameSeenByAi() {
        when(bridge.tools()).thenReturn(Flux.just(new PluginToolBridge.Tool("taiwanization",
            "convert_text", "taiwanization__convert_text", "轉換", "說明", true, Map.of())));
        assertThat(call("list_linked_tools", Map.of())).containsEntry("tools", List.of(
            Map.of("protocolName", "taiwanization__convert_text", "title", "轉換",
                "description", "說明", "readOnly", true)));
    }

    @Test
    void rejectsInvalidArguments() {
        when(analysis.check(eq("nope"), any()))
            .thenReturn(Mono.error(new IllegalArgumentException("找不到文章")));
        assertInvalid("get_overview", Map.of("days", 5));
        assertInvalid("get_overview", Map.of("days", "7"));
        assertInvalid("check_draft", Map.of());
        assertInvalid("check_draft", Map.of("content", "a".repeat(200_001)));
        assertInvalid("check_draft", Map.of("postName", "nope"));
    }

    private void assertInvalid(String name, Map<String, Object> args) {
        assertThatThrownBy(() -> call(name, args)).isInstanceOfSatisfying(McpToolException.class,
            e -> assertThat(e.code()).isEqualTo("INVALID_ARGUMENT"));
    }
}
