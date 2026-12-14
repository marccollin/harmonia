package dev.harmonia.core.validation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Counts validated expressions and records why some expressions remain dynamic. */
public record ValidationCoverage(
        int validExpressions,
        int invalidExpressions,
        int dynamicExpressions,
        Map<DynamicReason, Integer> dynamicReasons) {
    public ValidationCoverage {
        if (validExpressions < 0 || invalidExpressions < 0 || dynamicExpressions < 0) {
            throw new IllegalArgumentException("coverage counts must be non-negative");
        }
        EnumMap<DynamicReason, Integer> ordered = new EnumMap<>(DynamicReason.class);
        ordered.putAll(dynamicReasons);
        dynamicReasons = Collections.unmodifiableMap(ordered);
    }

    /** Creates a coverage summary with no checked expressions. */
    public static ValidationCoverage empty() {
        return new ValidationCoverage(0, 0, 0, Map.of());
    }

    /** Returns a new summary with {@code result} included. */
    public ValidationCoverage plus(TypeResult result) {
        return switch (result.state()) {
            case VALID -> new ValidationCoverage(
                    validExpressions + 1, invalidExpressions, dynamicExpressions, dynamicReasons);
            case INVALID -> new ValidationCoverage(
                    validExpressions, invalidExpressions + 1, dynamicExpressions, dynamicReasons);
            case DYNAMIC -> {
                EnumMap<DynamicReason, Integer> reasons = new EnumMap<>(DynamicReason.class);
                reasons.putAll(dynamicReasons);
                reasons.merge(result.dynamicReason().orElseThrow(), 1, Integer::sum);
                yield new ValidationCoverage(
                        validExpressions, invalidExpressions, dynamicExpressions + 1, reasons);
            }
        };
    }

    /** Returns the share of dynamic expressions among all checked expressions, from 0 to 100. */
    public double dynamicPercent() {
        int total = validExpressions + invalidExpressions + dynamicExpressions;
        return total == 0 ? 0 : dynamicExpressions * 100.0 / total;
    }

    /** Formats the expression counts for build logs. */
    public String summary() {
        StringBuilder result = new StringBuilder("Tier 2 coverage: valid=")
                .append(validExpressions)
                .append(", invalid=")
                .append(invalidExpressions)
                .append(", dynamic=")
                .append(dynamicExpressions);
        if (!dynamicReasons.isEmpty()) {
            result.append(" [");
            boolean first = true;
            for (Map.Entry<DynamicReason, Integer> entry : dynamicReasons.entrySet()) {
                if (!first) {
                    result.append(", ");
                }
                first = false;
                result.append(entry.getKey()).append('=').append(entry.getValue());
            }
            result.append(']');
        }
        return result.toString();
    }
}
