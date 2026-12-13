package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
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
        if (viewName.endsWith(".html")) {
            return viewName;
        }
        return prefix + viewName + ".html";
    }

    private static String normalizePrefix(String prefix) {
        if (prefix == null) {
            throw new IllegalArgumentException("Harmonia template prefix must not be null");
        }
        String normalized = prefix.trim();
        if (normalized.startsWith("classpath:")) {
            normalized = normalized.substring("classpath:".length());
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (!normalized.isEmpty() && !normalized.endsWith("/")) {
            normalized += "/";
        }
        return normalized;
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
            engine.renderTemplate(
                    name,
                    RenderContext.strict(variables)
                            .withLocale(locale)
                            .withMessageResolver(messages),
                    response.getWriter());
        }
    }
}
