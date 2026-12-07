package dev.harmonia.testkit.framework;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory class loader used to prove digest-based development reload without file-system polling. */
public final class MutableTemplateClassLoader extends ClassLoader {
    private final Map<String, String> resources = new ConcurrentHashMap<>();

    public MutableTemplateClassLoader() {
        super(MutableTemplateClassLoader.class.getClassLoader());
    }

    public void put(String path, String content) {
        resources.put(path, content);
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        String content = resources.get(name);
        return content == null ? super.getResourceAsStream(name)
                : new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
