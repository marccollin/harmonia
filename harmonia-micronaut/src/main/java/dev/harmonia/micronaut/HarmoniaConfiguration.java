package dev.harmonia.micronaut;

import io.micronaut.context.annotation.ConfigurationProperties;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties("harmonia")
public class HarmoniaConfiguration {
    private boolean enabled = true;
    private boolean development;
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

    /** Directories searched for templates before the class path in development mode. */
    public List<String> getDevelopmentSources() {
        return developmentSources;
    }

    public void setDevelopmentSources(List<String> developmentSources) {
        this.developmentSources = developmentSources;
    }
}
