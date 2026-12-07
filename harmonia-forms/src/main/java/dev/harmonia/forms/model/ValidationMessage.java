package dev.harmonia.forms.model;

import java.util.Objects;

/** A caller-supplied validation message; this library does not perform request binding. */
public record ValidationMessage(String code, String message) {
    public ValidationMessage {
        code = Objects.requireNonNull(code, "code");
        message = Objects.requireNonNull(message, "message");
    }
}
