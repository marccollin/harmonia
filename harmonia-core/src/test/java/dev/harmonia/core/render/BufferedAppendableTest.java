package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import org.junit.jupiter.api.Test;

class BufferedAppendableTest {
    @Test
    void batches_small_appends_and_keeps_every_character_in_order() throws IOException {
        CountingWriter target = new CountingWriter();
        BufferedAppendable output = new BufferedAppendable(target, 8);
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            output.append("ab").append('c').append(new StringBuilder("xyz"), 1, 3).append((CharSequence) null);
            expected.append("abcyznull");
        }
        output.append("a-very-long-text-over-the-buffer-capacity");
        expected.append("a-very-long-text-over-the-buffer-capacity");
        output.flush();
        assertEquals(expected.toString(), target.toString());
        assertEquals(true, target.writes < 200, "writes: " + target.writes);
    }

    private static final class CountingWriter extends Writer {
        private final StringWriter delegate = new StringWriter();
        int writes;

        @Override public void write(char[] chars, int offset, int length) {
            writes++;
            delegate.write(chars, offset, length);
        }
        @Override public Writer append(CharSequence text, int start, int end) {
            writes++;
            delegate.append(text, start, end);
            return this;
        }
        @Override public void flush() {}
        @Override public void close() {}
        @Override public String toString() { return delegate.toString(); }
    }
}
