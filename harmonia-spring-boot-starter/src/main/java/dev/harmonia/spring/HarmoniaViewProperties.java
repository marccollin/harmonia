package dev.harmonia.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("spring.harmonia")
public class HarmoniaViewProperties {
    private String prefix = "classpath:/templates/";

    public String getPrefix() {
        return prefix;
    }

    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }
}
