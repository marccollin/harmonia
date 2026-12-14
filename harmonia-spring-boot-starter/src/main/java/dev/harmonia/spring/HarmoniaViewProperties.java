package dev.harmonia.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("spring.harmonia")
public class HarmoniaViewProperties {
    private String prefix = "classpath:/templates/";
    private boolean streaming;
    private int chunkSize = HarmoniaReactiveViewResolver.DEFAULT_CHUNK_SIZE;

    /** WebFlux only: write the page in chunks instead of rendering it fully first. */
    public boolean isStreaming() {
        return streaming;
    }

    public void setStreaming(boolean streaming) {
        this.streaming = streaming;
    }

    /** WebFlux streaming only: characters buffered before a chunk is written. */
    public int getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    public String getPrefix() {
        return prefix;
    }

    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }
}
