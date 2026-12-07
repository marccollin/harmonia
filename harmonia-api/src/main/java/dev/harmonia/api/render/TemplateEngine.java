package dev.harmonia.api.render;

import java.io.IOException;
import java.util.Map;

/** Renders registered templates and components using an application model. */
public interface TemplateEngine {
    /**
     * Renders a template to the supplied output.
     *
     * @param template the registered template path
     * @param context variables and rendering policies for this invocation
     * @param output destination for the generated markup
     * @throws IOException if writing to {@code output} fails
     */
    void renderTemplate(String template, RenderContext context, Appendable output) throws IOException;

    /**
     * Renders a component with the supplied parameters and slot content.
     *
     * @param component registered component name
     * @param parameters values supplied to the component
     * @param slots content available to the component's declared slots
     * @param context variables and rendering policies for this invocation
     * @param output destination for the generated markup
     * @throws IOException if writing to {@code output} fails
     */
    void renderComponent(
            String component,
            Map<String, ?> parameters,
            Map<String, SlotContent> slots,
            RenderContext context,
            Appendable output)
            throws IOException;

    /**
     * Renders a template into a new in-memory string.
     *
     * @param template the registered template path
     * @param context variables and rendering policies for this invocation
     * @return rendered markup
     * @throws RenderingException if writing to the in-memory buffer fails
     */
    default String renderTemplate(String template, RenderContext context) {
        StringBuilder output = new StringBuilder();
        try {
            renderTemplate(template, context, output);
        } catch (IOException exception) {
            throw new RenderingException("Unexpected failure writing to an in-memory buffer", exception);
        }
        return output.toString();
    }
}
