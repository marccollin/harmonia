package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.render.BufferedAppendable;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;

public final class HarmoniaViewResolver implements ViewResolver, Ordered {

    /** Runs before BeanNameViewResolver and InternalResourceViewResolver so other resolvers still work. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 20;
    }

    private final TemplateEngine engine;
    private final MessageResolver messages;
    private final String prefix;

    public HarmoniaViewResolver(TemplateEngine engine) {
        this(engine, MessageResolver.NONE, "classpath:/templates/");
    }

    public HarmoniaViewResolver(TemplateEngine engine, MessageResolver messages) {
        this(engine, messages, "classpath:/templates/");
    }

    public HarmoniaViewResolver(TemplateEngine engine, MessageResolver messages, String prefix) {
        this.engine = engine;
        this.messages = messages;
        this.prefix = normalizePrefix(prefix);
    }

    @Override
    public View resolveViewName(String viewName, Locale locale) {
        return new HarmoniaView(templatePath(viewName), locale);
    }

    private String templatePath(String viewName) {
        return TemplatePaths.templatePath(prefix, viewName);
    }

    private static String normalizePrefix(String prefix) {
        return TemplatePaths.normalizePrefix(prefix);
    }

    private final class HarmoniaView implements View {
        private final String name;
        private final Locale locale;

        private HarmoniaView(String name, Locale locale) {
            this.name = name;
            this.locale = locale;
        }

        @Override
        public String getContentType() {
            return "text/html;charset=UTF-8";
        }

        @Override
        public void render(
                Map<String, ?> model,
                jakarta.servlet.http.HttpServletRequest request,
                jakarta.servlet.http.HttpServletResponse response)
                throws Exception {
            Map<String, Object> variables = new LinkedHashMap<>();
            if (model != null) {
                model.forEach(variables::put);
            }
            response.setContentType(getContentType());
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            BufferedAppendable output = new BufferedAppendable(response.getWriter());
            try {
                engine.renderTemplate(
                        name,
                        RenderContext.strict(variables)
                                .withLocale(locale)
                                .withMessageResolver(messages),
                        output);
            } finally {
                output.flush();
            }
        }
    }
}
