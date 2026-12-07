package dev.harmonia.api.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class StaticTypeContractTest {
    @Test
    void contracts_are_immutable_ordered_and_indexed() {
        List<StaticMemberContract> source = new ArrayList<>(List.of(
                new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String"),
                new StaticMemberContract(
                        "format", StaticMemberContract.Kind.METHOD, List.of("java.lang.String"), "java.lang.String")));
        StaticTypeContract product = new StaticTypeContract("example.Product", source);
        source.clear();
        StaticTypeRegistry registry = StaticTypeRegistry.of(List.of(product));

        assertEquals(List.of("name", "format"), product.members().stream()
                .map(StaticMemberContract::name)
                .toList());
        assertEquals(product, registry.find("example.Product").orElseThrow());
        assertThrows(UnsupportedOperationException.class, () -> product.members().clear());
    }

    @Test
    void rejects_duplicate_static_member_signatures() {
        StaticMemberContract name = new StaticMemberContract(
                "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String");
        assertThrows(
                IllegalArgumentException.class,
                () -> new StaticTypeContract("example.Product", List.of(name, name)));
    }
}
