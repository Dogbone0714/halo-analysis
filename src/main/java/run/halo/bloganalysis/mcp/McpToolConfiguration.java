package run.halo.bloganalysis.mcp;

import org.pf4j.PluginWrapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.bloganalysis.analytics.AnalysisService;

/**
 * 只有在安裝並啟用官方 MCP Server 外掛時才註冊。條件必須寫成字串類別名稱：
 * 沒有 MCP Server 時，執行環境中不存在該 API 類別。
 */
@Configuration
@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")
public class McpToolConfiguration {

    @Bean
    PluginToolBridge pluginToolBridge(ExtensionGetter extensionGetter, PluginWrapper wrapper) {
        return new ExtensionToolBridge(extensionGetter, wrapper);
    }

    @Bean
    AnalysisMcpToolProvider analysisMcpToolProvider(AnalysisService analysis,
        PluginToolBridge bridge) {
        return new AnalysisMcpToolProvider(analysis, bridge);
    }
}
