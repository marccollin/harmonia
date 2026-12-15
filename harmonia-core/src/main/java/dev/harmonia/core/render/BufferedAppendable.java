package dev.harmonia.core.render;

import java.io.Flushable;
import java.io.IOException;
import java.io.Writer;
import java.util.Objects;

/**
 * Batches the many small appends of a render into few writes on a synchronized {@link Writer}, such as a servlet
 * response writer. Call {@link #flush()} once rendering is done; the target writer itself is not flushed or closed.
 */
public final class BufferedAppendable implements Appendable, Flushable {
    private static final int DEFAULT_CAPACITY = 8192;

    private final Writer target;
    private final char[] buffer;
    private int length;

    public BufferedAppendable(Writer target) {
        this(target, DEFAULT_CAPACITY);
    }

    public BufferedAppendable(Writer target, int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Capacity must be positive");
        }
        this.target = Objects.requireNonNull(target, "target");
        this.buffer = new char[capacity];
    }

    @Override
    public Appendable append(CharSequence text) throws IOException {
        CharSequence value = text == null ? "null" : text;
        return append(value, 0, value.length());
    }

    @Override
    public Appendable append(CharSequence text, int start, int end) throws IOException {
        CharSequence value = text == null ? "null" : text;
        Objects.checkFromToIndex(start, end, value.length());
        int remaining = end - start;
        if (remaining > buffer.length) {
            flushBuffer();
            target.append(value, start, end);
            return this;
        }
        if (remaining > buffer.length - length) {
            flushBuffer();
        }
        if (value instanceof String string) {
            string.getChars(start, end, buffer, length);
        } else {
            for (int index = start; index < end; index++) {
                buffer[length + index - start] = value.charAt(index);
            }
        }
        length += remaining;
        return this;
    }

    @Override
    public Appendable append(char c) throws IOException {
        if (length == buffer.length) {
            flushBuffer();
        }
        buffer[length++] = c;
        return this;
    }

    /** Writes any buffered characters to the target writer. */
    @Override
    public void flush() throws IOException {
        flushBuffer();
    }

    private void flushBuffer() throws IOException {
        if (length > 0) {
            int pending = length;
            length = 0;
            target.write(buffer, 0, pending);
        }
    }
}
