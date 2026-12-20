package dev.harmonia.benchmarks.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.core.render.CompiledProgram;
import dev.harmonia.core.render.CompiledRuntime;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Through the real build, generated registry and engine, the component calls of the benchmark pages are linked
 * for direct calls. A call that is not linked renders the same output more slowly, so only this catches it.
 */
class DirectComponentCallTest {
    @Test
    void componentCallsOfTheBenchmarkPagesAreLinked() throws ReflectiveOperationException {
        ComponentRegistry registry = ServiceLoader.load(ComponentRegistryProvider.class).findFirst().orElseThrow().registry();
        HarmoniaTemplateEngine engine = new HarmoniaTemplateEngine(
                RegistryTemplateLoader.load(registry, DirectComponentCallTest.class.getClassLoader()), registry, true);

        Map<String, String> linked = linked(engine);

        assertEquals("order-card status-badge", linked.get("orders-components.html"), linked.toString());
        assertEquals("status-badge", linked.get("components/line-item.html"), linked.toString());
    }

    /** By template, the components its bound renderer is linked to, and those it calls directly but is not. */
    private static Map<String, String> linked(HarmoniaTemplateEngine engine) throws ReflectiveOperationException {
        Field executorField = HarmoniaTemplateEngine.class.getDeclaredField("executor");
        executorField.setAccessible(true);
        Object executor = executorField.get(engine);
        Field compiledField = executor.getClass().getDeclaredField("compiled");
        compiledField.setAccessible(true);
        Map<String, String> result = new TreeMap<>();
        for (Object bound : ((Map<?, ?>) compiledField.get(executor)).values()) {
            Method programAccessor = bound.getClass().getDeclaredMethod("program");
            Method runtimeAccessor = bound.getClass().getDeclaredMethod("runtime");
            programAccessor.setAccessible(true);
            runtimeAccessor.setAccessible(true);
            CompiledProgram program = (CompiledProgram) programAccessor.invoke(bound);
            CompiledRuntime runtime = (CompiledRuntime) runtimeAccessor.invoke(bound);
            List<String> names = new ArrayList<>();
            for (int index = 0; index < program.calleeCount(); index++) {
                names.add(runtime.callee(index) != null ? program.calleeName(index) : "NOT-LINKED:" + program.calleeName(index));
            }
            if (!names.isEmpty()) {
                names.sort(null);
                result.put(program.templatePath(), String.join(" ", names));
            }
        }
        return result;
    }
}
