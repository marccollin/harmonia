package dev.harmonia.spring;

/** Maps view names to template resource paths for both servlet and reactive view resolvers. */
final class TemplatePaths {
    private TemplatePaths() {
    }

    static String normalizePrefix(String prefix) {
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

    static String templatePath(String normalizedPrefix, String viewName) {
        return viewName.endsWith(".html") ? viewName : normalizedPrefix + viewName + ".html";
    }
}
