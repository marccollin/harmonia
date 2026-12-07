package dev.harmonia.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("harmonia")
public class HarmoniaProperties {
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
