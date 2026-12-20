package dev.harmonia.spring;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("harmonia")
public class HarmoniaProperties {
    private boolean enabled = true;
    private boolean development;
    /**
     * In development mode, directories searched before the class path for templates, such as
     * {@code src/main/resources}, so that saving a template is enough; relative to the working directory.
     */
    private List<String> developmentSources = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isDevelopment() {
        return development;
    }

    public void setDevelopment(boolean development) {
        this.development = development;
    }

    public List<String> getDevelopmentSources() {
        return developmentSources;
    }

    public void setDevelopmentSources(List<String> developmentSources) {
        this.developmentSources = developmentSources;
    }
}
