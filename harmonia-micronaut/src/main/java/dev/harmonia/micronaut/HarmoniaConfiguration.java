package dev.harmonia.micronaut;

import io.micronaut.context.annotation.ConfigurationProperties;

@ConfigurationProperties("harmonia")
public class HarmoniaConfiguration {
    private boolean enabled = true;
    private boolean development;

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
}
