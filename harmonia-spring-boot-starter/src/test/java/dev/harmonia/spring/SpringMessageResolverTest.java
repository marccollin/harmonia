package dev.harmonia.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

final class SpringMessageResolverTest {
    @Test
    void resolves_spring_messages_with_arguments_and_locale() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage("welcome", Locale.FRENCH, "Bienvenue {0}");

        assertEquals(
                "Bienvenue Camille",
                new SpringMessageResolver(source)
                        .resolve("welcome", List.of("Camille"), Locale.FRENCH)
                        .orElseThrow());
    }
}
