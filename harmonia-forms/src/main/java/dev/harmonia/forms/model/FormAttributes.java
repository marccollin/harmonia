package dev.harmonia.forms.model;

import java.util.Objects;

/** Safe, explicitly supported HTML attributes shared by form controls. */
public record FormAttributes(
        String placeholder,
        String autocomplete,
        String accept,
        boolean required,
        boolean disabled,
        boolean readOnly,
        String describedBy,
        boolean invalid) {
    public FormAttributes {
        placeholder = requiredText(placeholder, "placeholder");
        autocomplete = requiredText(autocomplete, "autocomplete");
        accept = requiredText(accept, "accept");
        describedBy = requiredText(describedBy, "describedBy");
    }

    public static FormAttributes none() {
        return new FormAttributes("", "", "", false, false, false, "", false);
    }

    private static String requiredText(String value, String name) {
        return Objects.requireNonNull(value, name);
    }
}
