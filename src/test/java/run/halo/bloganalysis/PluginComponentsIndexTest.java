package run.halo.bloganalysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import run.halo.bloganalysis.analytics.AnalysisService;
import run.halo.bloganalysis.analytics.SiteService;
import run.halo.bloganalysis.console.ConsoleEndpoint;
import run.halo.bloganalysis.mcp.McpToolConfiguration;
import run.halo.bloganalysis.store.EventStore;
import run.halo.bloganalysis.track.CollectEndpoint;
import run.halo.bloganalysis.track.InteractionWebFilter;
import run.halo.bloganalysis.track.TrackerHeadProcessor;

/** Halo 只會註冊 META-INF/plugin-components.idx 中列出的類別；少了它，外掛能安裝卻不會作用。 */
class PluginComponentsIndexTest {

    @Test
    void indexListsEveryComponent() throws IOException {
        try (var in = getClass().getClassLoader()
            .getResourceAsStream("META-INF/plugin-components.idx")) {
            assertThat(in).isNotNull();
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(l -> !l.startsWith("#")).toList())
                .containsExactlyInAnyOrderElementsOf(List.of(BlogAnalysisPlugin.class,
                    SettingsService.class, AnalysisService.class, SiteService.class,
                    ConsoleEndpoint.class, McpToolConfiguration.class, EventStore.class,
                    CollectEndpoint.class, InteractionWebFilter.class, TrackerHeadProcessor.class)
                    .stream().map(Class::getName).toList());
        }
    }
}
