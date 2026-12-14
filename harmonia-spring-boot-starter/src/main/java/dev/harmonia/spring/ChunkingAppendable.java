package dev.harmonia.spring;

import java.io.IOException;

/** Buffers rendered markup and hands it over in chunks of at least {@code chunkSize} characters. */
final class ChunkingAppendable implements Appendable {
    @FunctionalInterface
    interface ChunkSink {
        void accept(String chunk) throws IOException;
    }

    private final StringBuilder buffer = new StringBuilder();
    private final int chunkSize;
    private final ChunkSink sink;

    ChunkingAppendable(int chunkSize, ChunkSink sink) {
        if (chunkSize < 1) {
            throw new IllegalArgumentException("Chunk size must be positive");
        }
        this.chunkSize = chunkSize;
        this.sink = sink;
    }

    @Override
    public Appendable append(CharSequence text) throws IOException {
        buffer.append(text);
        emitIfFull();
        return this;
    }

    @Override
    public Appendable append(CharSequence text, int start, int end) throws IOException {
        buffer.append(text, start, end);
        emitIfFull();
        return this;
    }

    @Override
    public Appendable append(char c) throws IOException {
        buffer.append(c);
        emitIfFull();
        return this;
    }

    /** Emits whatever is still buffered. Nothing is emitted for an empty buffer. */
    void finish() throws IOException {
        if (!buffer.isEmpty()) {
            sink.accept(buffer.toString());
            buffer.setLength(0);
        }
    }

    private void emitIfFull() throws IOException {
        if (buffer.length() < chunkSize) {
            return;
        }
        int end = buffer.length();
        // Keep a dangling high surrogate for the next chunk so each chunk encodes to valid UTF-8.
        if (Character.isHighSurrogate(buffer.charAt(end - 1))) {
            end--;
        }
        if (end == 0) {
            return;
        }
        String chunk = buffer.substring(0, end);
        buffer.delete(0, end);
        sink.accept(chunk);
    }
}
