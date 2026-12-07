package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.MessageSource;

public final class SpringMessageResolver implements MessageResolver {
    private final MessageSource messages;

    public SpringMessageResolver(MessageSource messages) {
        this.messages = Objects.requireNonNull(messages, "messages");
    }

    @Override
    public Optional<String> resolve(String key, List<?> arguments, Locale locale) {
        return Optional.ofNullable(messages.getMessage(key, arguments.toArray(), null, locale));
    }
}
