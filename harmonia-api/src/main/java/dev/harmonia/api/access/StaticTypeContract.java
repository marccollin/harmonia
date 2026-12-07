package dev.harmonia.api.access;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Describes the members of a type available to build-time template validation. */
public record StaticTypeContract(String typeSignature, List<StaticMemberContract> members) {
    public StaticTypeContract {
        Objects.requireNonNull(typeSignature, "typeSignature");
        if (typeSignature.isBlank()) {
            throw new IllegalArgumentException("typeSignature must not be blank");
        }
        members = List.copyOf(members);
        Set<String> signatures = new HashSet<>();
        for (StaticMemberContract member : members) {
            String signature = member.kind() + ":" + member.name() + ":" + member.argumentTypes();
            if (!signatures.add(signature)) {
                throw new IllegalArgumentException("duplicate static member: " + signature);
            }
        }
    }
}
