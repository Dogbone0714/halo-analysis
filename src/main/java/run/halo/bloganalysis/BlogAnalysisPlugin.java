package run.halo.bloganalysis;

import org.springframework.stereotype.Component;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;

/** 部落格分析外掛。 */
@Component
public class BlogAnalysisPlugin extends BasePlugin {

    public BlogAnalysisPlugin(PluginContext pluginContext) {
        super(pluginContext);
    }
}
