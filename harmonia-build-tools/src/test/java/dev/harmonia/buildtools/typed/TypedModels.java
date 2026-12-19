package dev.harmonia.buildtools.typed;

import dev.harmonia.api.access.AccessMember;
import dev.harmonia.api.access.AccessResult;
import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Models for the typed compiled-renderer tests, with accessors written the way the annotation processor
 * generates them. Nested on purpose: generated code must use their canonical names.
 */
public final class TypedModels {
    private TypedModels() {
    }

    public record Line(String name, boolean flag, int qty, BigDecimal price, String nullable) {
    }

    /** A getter/field bean that is not final: a subclass has no accessor of its own. */
    public static class Bean {
        private final String label;
        private final boolean active;
        public String code;

        public Bean(String label, boolean active, String code) {
            this.label = label;
            this.active = active;
            this.code = code;
        }

        public String getLabel() {
            return label;
        }

        public boolean isActive() {
            return active;
        }
    }

    /** Has no accessor: the interpreter cannot read it, so the compiled renderer must not either. */
    public static class SubBean extends Bean {
        public SubBean(String label, boolean active, String code) {
            super(label, active, code);
        }

        @Override
        public String getLabel() {
            return "sub-" + super.getLabel();
        }
    }

    public record Boom(String v) {
        @Override
        public String v() {
            throw new IllegalStateException("boom");
        }
    }

    public static final String LINE = "dev.harmonia.buildtools.typed.TypedModels.Line";
    public static final String BEAN = "dev.harmonia.buildtools.typed.TypedModels.Bean";
    public static final String BOOM = "dev.harmonia.buildtools.typed.TypedModels.Boom";

    public static final ModelAccessorRegistry ACCESSORS = type -> Optional.ofNullable(Map.<Class<?>, ModelAccessor>of(
            Line.class, new LineAccessor(), Bean.class, new BeanAccessor(), Boom.class, new BoomAccessor()).get(type));

    public static List<StaticTypeContract> staticTypes() {
        return List.of(
                new StaticTypeContract(LINE, List.of(
                        property("name", "java.lang.String"), property("flag", "boolean"), property("qty", "int"),
                        property("price", "java.math.BigDecimal"), property("nullable", "java.lang.String"))),
                new StaticTypeContract(BEAN, List.of(
                        property("label", "java.lang.String"), property("active", "boolean"),
                        property("code", "java.lang.String"))),
                new StaticTypeContract(BOOM, List.of(property("v", "java.lang.String"))));
    }

    /** How each property is read in Java, as the processor records it. */
    public static Map<String, Map<String, String>> javaAccess() {
        return Map.of(
                LINE, Map.of("name", "name()", "flag", "flag()", "qty", "qty()", "price", "price()",
                        "nullable", "nullable()"),
                BEAN, Map.of("label", "getLabel()", "active", "isActive()", "code", "code"),
                BOOM, Map.of("v", "v()"));
    }

    private static StaticMemberContract property(String name, String type) {
        return new StaticMemberContract(name, StaticMemberContract.Kind.PROPERTY, List.of(), type);
    }

    private static AccessMember member(int id, String name, String type) {
        return new AccessMember(id, name, AccessMember.Kind.PROPERTY, List.of(), type);
    }

    private abstract static class Accessor implements ModelAccessor {
        public AccessResult invoke(Object target, int id, Object[] arguments) {
            return AccessResult.unresolved();
        }

        public AccessResult index(Object target, Object index) {
            return AccessResult.unresolved();
        }
    }

    private static final class LineAccessor extends Accessor {
        public Class<?> modelType() {
            return Line.class;
        }

        public List<AccessMember> members() {
            return List.of(member(0, "name", "java.lang.String"), member(1, "flag", "boolean"),
                    member(2, "qty", "int"), member(3, "price", "java.math.BigDecimal"),
                    member(4, "nullable", "java.lang.String"));
        }

        public AccessResult read(Object target, int id) {
            Line value = (Line) target;
            return switch (id) {
                case 0 -> AccessResult.resolved(value.name());
                case 1 -> AccessResult.resolved(value.flag());
                case 2 -> AccessResult.resolved(value.qty());
                case 3 -> AccessResult.resolved(value.price());
                case 4 -> AccessResult.resolved(value.nullable());
                default -> AccessResult.unresolved();
            };
        }
    }

    private static final class BeanAccessor extends Accessor {
        public Class<?> modelType() {
            return Bean.class;
        }

        public List<AccessMember> members() {
            return List.of(member(0, "label", "java.lang.String"), member(1, "active", "boolean"),
                    member(2, "code", "java.lang.String"));
        }

        public AccessResult read(Object target, int id) {
            Bean value = (Bean) target;
            return switch (id) {
                case 0 -> AccessResult.resolved(value.getLabel());
                case 1 -> AccessResult.resolved(value.isActive());
                case 2 -> AccessResult.resolved(value.code);
                default -> AccessResult.unresolved();
            };
        }
    }

    private static final class BoomAccessor extends Accessor {
        public Class<?> modelType() {
            return Boom.class;
        }

        public List<AccessMember> members() {
            return List.of(member(0, "v", "java.lang.String"));
        }

        public AccessResult read(Object target, int id) {
            return id == 0 ? AccessResult.resolved(((Boom) target).v()) : AccessResult.unresolved();
        }
    }
}
