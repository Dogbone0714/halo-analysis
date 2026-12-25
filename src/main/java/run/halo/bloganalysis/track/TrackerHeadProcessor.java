package run.halo.bloganalysis.track;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.ITemplateContext;
import org.thymeleaf.model.IModel;
import org.thymeleaf.processor.element.IElementModelStructureHandler;
import reactor.core.publisher.Mono;
import run.halo.app.theme.dialect.TemplateHeadProcessor;
import run.halo.bloganalysis.SettingsService;

/** 在前台頁面注入統計程式。內容不含任何訪客資料，因此可以安全地被頁面快取。 */
@Component
public class TrackerHeadProcessor implements TemplateHeadProcessor {

    private final SettingsService settings;
    private final String snippet;

    public TrackerHeadProcessor(SettingsService settings) {
        this.settings = settings;
        this.snippet = "\n<script id=\"blog-analysis\">" + script() + "</script>\n";
    }

    @Override
    public Mono<Void> process(ITemplateContext context, IModel model,
        IElementModelStructureHandler structureHandler) {
        return settings.get()
            .filter(s -> s.enabled())
            .doOnNext(s -> model.add(context.getModelFactory().createText(snippet)))
            .then();
    }

    private static String script() {
        var resource = new ClassPathResource("tracker.js", TrackerHeadProcessor.class.getClassLoader());
        try (var in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
