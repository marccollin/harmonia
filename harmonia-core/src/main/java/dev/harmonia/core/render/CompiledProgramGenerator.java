package dev.harmonia.core.render;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.Interpolation;
import dev.harmonia.core.render.PreparedPrograms.InterpolationPart;
import dev.harmonia.core.render.PreparedPrograms.InterpolationText;
import dev.harmonia.core.render.PreparedPrograms.InterpolationValue;
import dev.harmonia.core.render.PreparedPrograms.PreparedAttribute;
import dev.harmonia.core.render.PreparedPrograms.PreparedDirective;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.PreparedPrograms.PreparedValue;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import dev.harmonia.core.type.TypeRef;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Writes the Java source of a {@link CompiledProgram} for a render program.
 *
 * <p>Static markup, element structure, {@code comp:each}, {@code comp:if}, {@code comp:unless},
 * {@code comp:with}, {@code comp:switch}, {@code comp:text}, {@code comp:utext}, start tags, dynamic
 * attributes and text interpolations are generated as straight-line code. Their expressions are compiled
 * to Java: variables bound by {@code comp:each} and {@code comp:with} live in Java locals, and properties
 * are read through per-site caches, or with a direct Java call guarded by an exact-class check where
 * {@link CompiledTypes} gives their static type. Compiled expressions have no side effects and give up
 * (the {@code F} marker) wherever the interpreter would see an unresolved value; the generated code then
 * evaluates that one expression with the interpreter, so unresolved-value policies and diagnostics are
 * unchanged.
 *
 * <p>For a component call, the parameter expressions and the slot contents are generated, the slot
 * contents as separate methods. Where {@link CompiledCalls} names the component and the call is valid
 * without the runtime's contract checks, the call goes directly to the component's generated renderer
 * once the engine has linked it; otherwise, and whenever a parameter value is unresolved, the runtime
 * renders the call. A component's own renderer gets a {@code direct} entry point for such calls.
 *
 * <p>Everything else is handed back to the interpreter one element or expression at a time, so the
 * output is identical to interpreted mode: {@code comp:raw}, a {@code comp:switch} whose children do not
 * fit in one generated method, method calls, indexes, {@code @{...}} URLs and {@code #{...}} messages.
 */
public final class CompiledProgramGenerator {
    private static final int MAX_CONSTANT = 16_000;
    private static final System.Logger LOGGER = System.getLogger(CompiledProgramGenerator.class.getName());
    private static final int CHUNK = 150;
    /** Most parameters a component called directly may have: they become arguments of its direct method. */
    private static final int MAX_ARGUMENTS = 200;
    private static final Set<String> STRUCTURAL = Set.of("comp:each", "comp:if", "comp:unless", "comp:text", "comp:utext");
    private static final Set<String> OPERATORS =
            Set.of("+", "==", "!=", "<", "<=", ">", ">=", "and", "or");
    private static final String EVALUATOR = "dev.harmonia.core.expression.ExpressionEvaluator";

    /** Returns the source of {@code packageName.className} for {@code program}, without type information. */
    public String generate(RenderProgram program, String packageName, String className) {
        return generate(program, packageName, className, CompiledTypes.none());
    }

    /**
     * Returns the source of {@code packageName.className} for {@code program}. Where {@code types} gives the
     * static type of a property's target, the property is read with a direct Java call, guarded by an
     * exact-class check that falls back to the generated accessor.
     */
    public String generate(RenderProgram program, String packageName, String className, CompiledTypes types) {
        return generate(program, packageName, className, types, CompiledCalls.none());
    }

    /**
     * Returns the source of {@code packageName.className} for {@code program}, with typed reads as above. When
     * {@code calls} gives the template's own component contract, the class gets a {@code direct} entry point
     * other renderers can call; calls to the components of {@code calls} that are statically valid call their
     * renderer directly once the engine has linked it, and go through the runtime otherwise.
     */
    public String generate(
            RenderProgram program, String packageName, String className, CompiledTypes types, CompiledCalls calls) {
        ExpressionParser parser = new ExpressionParser();
        RenderPreparation preparation = new RenderPreparation(parser);
        PreparedPrograms prepared = preparation.prepare(List.of(program));
        ValueResolver resolver = new ValueResolver(new ExpressionEvaluator(type -> Optional.empty()), parser);
        Emitter emitter = new Emitter(
                prepared, preparation, new StartTagWriter(resolver, new Interpolator(resolver)), types, calls);
        emitter.path = program.template().resource().logicalPath();
        emitter.children(program.instructions(), 1);
        emitter.flush(1);
        String path = program.template().resource().logicalPath();
        StringBuilder source = new StringBuilder();
        if (!packageName.isEmpty()) {
            source.append("package ").append(packageName).append(";\n\n");
        }
        source.append("import dev.harmonia.core.render.CompiledRuntime;\n\n")
                .append("/** Generated from ").append(comment(path)).append("; do not edit. */\n")
                .append("public final class ").append(className)
                .append(" extends dev.harmonia.core.render.CompiledProgram {\n")
                .append("  public String templatePath() { return ").append(literal(path)).append("; }\n")
                .append("  public String sourceDigest() { return ")
                .append(literal(program.template().resource().sha256())).append("; }\n")
                .append("  public int siteCount() { return ").append(emitter.site).append("; }\n")
                .append(emitter.fragmentMembers())
                .append(emitter.calleeMembers()).append('\n')
                .append("  private static final Object F = CompiledRuntime.FAIL;\n")
                .append(entryPoints(calls.self(), emitter))
                .append(emitter.fields).append('\n')
                .append(emitter.methods)
                .append(emitter.callSlotsMember()).append('\n')
                .append("}\n");
        return source.toString();
    }

    /**
     * The render method, and for a component the entry point for direct calls. A component's body is a method
     * that receives the frame and every parameter value as arguments: {@code render} passes the frame the runtime
     * built and looks up the parameters the body reads, {@code direct} passes the values of the call and no frame,
     * which the body builds, as a runtime call would, only if its code hands something to the runtime.
     */
    private static String entryPoints(ComponentContract self, Emitter emitter) {
        String signature = "(CompiledRuntime rt, dev.harmonia.core.render.RenderFrame frame,"
                + " dev.harmonia.api.render.RenderContext ctx, Appendable out,"
                + " java.util.Map<String, dev.harmonia.api.render.SlotContent> slots";
        if (self == null) {
            return "  @Override\n  protected void render" + signature + ") throws java.io.IOException {\n"
                    + emitter.roots() + emitter.code + "  }\n";
        }
        List<String> parameterNames = self.parameters().stream().map(ParameterContract::name).toList();
        Set<String> passed = new LinkedHashSet<>();
        StringBuilder declaration = new StringBuilder();
        StringBuilder looked = new StringBuilder();
        StringBuilder given = new StringBuilder();
        StringBuilder locals = new StringBuilder();
        for (int index = 0; index < parameterNames.size(); index++) {
            String name = parameterNames.get(index);
            String local = emitter.rootLocals.get(name);
            declaration.append(", Object arg").append(index);
            given.append(", arg").append(index);
            if (local == null) {
                // Not read by the body; the frame, which has it, is given whenever this value is not.
                looked.append(", null");
            } else {
                passed.add(name);
                looked.append(", rt.root(frame, ").append(literal(name)).append(")");
                locals.append(indent(1)).append("Object ").append(local).append(" = arg").append(index).append(";\n");
            }
        }
        List<String> names = parameterNames.stream().map(CompiledProgramGenerator::literal).toList();
        return "  private static final String[] PARAMETERS = {" + String.join(", ", names) + "};\n"
                + "  private static final java.util.List<String> DIRECT_PARAMETERS = java.util.List.of(PARAMETERS);\n"
                + "  public java.util.List<String> directParameters() { return DIRECT_PARAMETERS; }\n"
                + "  @Override\n  protected void render" + signature + ") throws java.io.IOException {\n"
                + "    body(rt, frame, ctx, out, slots" + looked + ");\n  }\n"
                + "  /** Renders this component with the values of its parameters in contract order. */\n"
                + "  public void direct(CompiledRuntime rt, dev.harmonia.api.render.RenderContext ctx, Appendable out,"
                + " java.util.Map<String, dev.harmonia.api.render.SlotContent> slots" + declaration + ")"
                + " throws java.io.IOException {\n"
                + "    body(rt, null, ctx, out, slots" + given + ");\n  }\n"
                + "  private void body" + signature + declaration + ") throws java.io.IOException {\n"
                + locals + emitter.roots(passed) + emitter.code + "  }\n";
    }

    private static String indent(int level) {
        return "  ".repeat(level + 1);
    }

    private static String comment(String value) {
        return value.replace("*/", "* /").replace("\n", " ").replace("\r", " ");
    }

    static String literal(String value) {
        StringBuilder result = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            switch (c) {
                case '\\' -> result.append("\\\\");
                case '"' -> result.append("\\\"");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7e) {
                        result.append(String.format("\\u%04x", (int) c));
                    } else {
                        result.append(c);
                    }
                }
            }
        }
        return result.append('"').toString();
    }

    /** Whether the expression can be compiled: no calls, indexes or URLs, and only known operators. */
    private static boolean eligible(Expression expression) {
        if (expression instanceof Expression.Literal literal) {
            Object value = literal.value();
            return value == null || value instanceof Boolean || value instanceof String
                    || value instanceof BigDecimal;
        }
        if (expression instanceof Expression.Variable) {
            return true;
        }
        if (expression instanceof Expression.Property property) {
            return eligible(property.target());
        }
        if (expression instanceof Expression.Unary unary) {
            return (unary.operator().equals("not") || unary.operator().equals("-")) && eligible(unary.operand());
        }
        if (expression instanceof Expression.Binary binary) {
            return OPERATORS.contains(binary.operator()) && eligible(binary.left()) && eligible(binary.right());
        }
        if (expression instanceof Expression.Elvis elvis) {
            return eligible(elvis.left()) && eligible(elvis.right());
        }
        if (expression instanceof Expression.Ternary ternary) {
            return eligible(ternary.condition()) && eligible(ternary.whenTrue()) && eligible(ternary.whenFalse());
        }
        return false;
    }

    private static void variables(Expression expression, Set<String> into) {
        if (expression instanceof Expression.Variable variable) {
            into.add(variable.name());
        } else if (expression instanceof Expression.Property property) {
            variables(property.target(), into);
        } else if (expression instanceof Expression.Unary unary) {
            variables(unary.operand(), into);
        } else if (expression instanceof Expression.Binary binary) {
            variables(binary.left(), into);
            variables(binary.right(), into);
        } else if (expression instanceof Expression.Elvis elvis) {
            variables(elvis.left(), into);
            variables(elvis.right(), into);
        } else if (expression instanceof Expression.Ternary ternary) {
            variables(ternary.condition(), into);
            variables(ternary.whenTrue(), into);
            variables(ternary.whenFalse(), into);
        }
    }

    private static final class Emitter {
        private final PreparedPrograms prepared;
        private final RenderPreparation preparation;
        private final StartTagWriter tags;
        private StringBuilder code = new StringBuilder();
        private final StringBuilder fields = new StringBuilder();
        private final StringBuilder methods = new StringBuilder();
        private StringBuilder pending = new StringBuilder();
        private Map<String, String> scope = new HashMap<>();
        /** Static type of each Java local holding a template variable, when known; locals are never reused. */
        private final Map<String, TypeRef> localTypes = new HashMap<>();
        private final CompiledTypes typed;
        private final CompiledCalls calls;
        /** The components called directly, by name, with their callee index. */
        private final Map<String, Integer> calleeIndexes = new LinkedHashMap<>();
        private Map<String, String> rootLocals = new LinkedHashMap<>();
        /**
         * In a fragment, the static types of the variables of the enclosing scopes, by template name: the
         * fragment reads them from the caller's frame, where they are the same variables.
         */
        private Map<String, TypeRef> outerTypes = Map.of();
        private final List<Integer> fragmentSites = new ArrayList<>();
        private final List<Integer> fragmentLengths = new ArrayList<>();
        private final Map<String, String> decimals = new LinkedHashMap<>();
        /** One property site per property name keeps the constructor small in very large templates. */
        private final Map<String, String> sites = new LinkedHashMap<>();
        private String path = "";
        private int site;
        private int ids;
        /**
         * The expression for the render frame in the code being written. In a component's body it builds the frame
         * on first use, since a direct call passes none: the frame is needed only by what the generated code hands
         * to the runtime. Fragments and split-off methods always receive a frame.
         */
        private String frameRef = "frame";
        /** Whether a direct call passes slot contents, so the class needs its {@code CallSlots} class. */
        private boolean callSlots;

        Emitter(PreparedPrograms prepared, RenderPreparation preparation, StartTagWriter tags, CompiledTypes typed,
                CompiledCalls calls) {
            this.prepared = prepared;
            this.preparation = preparation;
            this.tags = tags;
            this.typed = typed;
            this.calls = calls;
            if (calls.self() != null) {
                List<String> arguments = new ArrayList<>();
                for (int index = 0; index < calls.self().parameters().size(); index++) {
                    arguments.add("arg" + index);
                }
                frameRef = "(frame != null ? frame : (frame = rt.componentFrame(ctx, PARAMETERS, new Object[] {"
                        + String.join(", ", arguments) + "})))";
            }
        }

        String calleeMembers() {
            if (calleeIndexes.isEmpty()) {
                return "";
            }
            List<String> names = new ArrayList<>();
            List<String> classes = new ArrayList<>();
            List<String> fingerprints = new ArrayList<>();
            List<String> orders = new ArrayList<>();
            calleeIndexes.keySet().forEach(name -> {
                CompiledCalls.Callee callee = calls.callees().get(name);
                names.add(literal(name));
                classes.add(literal(callee.className()));
                fingerprints.add(literal(CompiledCalls.fingerprint(callee.contract())));
                orders.add("java.util.List.of(" + String.join(", ", callee.contract().parameters().stream()
                        .map(parameter -> literal(parameter.name())).toList()) + ")");
            });
            return "  private static final String[] CALLEE_NAMES = {" + String.join(", ", names) + "};\n"
                    + "  private static final String[] CALLEE_CLASSES = {" + String.join(", ", classes) + "};\n"
                    + "  private static final String[] CALLEE_CONTRACTS = {" + String.join(", ", fingerprints) + "};\n"
                    + "  public int calleeCount() { return " + calleeIndexes.size() + "; }\n"
                    + "  public String calleeName(int index) { return CALLEE_NAMES[index]; }\n"
                    + "  public String calleeClass(int index) { return CALLEE_CLASSES[index]; }\n"
                    + "  public String calleeFingerprint(int index) { return CALLEE_CONTRACTS[index]; }\n"
                    + "  private static final java.util.List<java.util.List<String>> CALLEE_PARAMETERS ="
                    + " java.util.List.of(" + String.join(", ", orders) + ");\n"
                    + "  public java.util.List<String> calleeParameters(int index) { return CALLEE_PARAMETERS.get(index); }\n";
        }

        /** The static type of {@code expression} in the current scope, or null when it is not known. */
        private TypeRef staticType(Expression expression) {
            if (expression instanceof Expression.Variable variable) {
                if (scope.containsKey(variable.name())) {
                    String local = scope.get(variable.name());
                    return local == null ? null : localTypes.get(local);
                }
                if (outerTypes.containsKey(variable.name())) {
                    return outerTypes.get(variable.name());
                }
                return typed.roots().get(variable.name());
            }
            if (expression instanceof Expression.Property property) {
                TypeRef target = staticType(property.target());
                return target == null ? null : typed.types().property(target, property.name()).orElse(null);
            }
            return null;
        }

        String roots() {
            return roots(Set.of());
        }

        /** Declarations of the root locals, except those of {@code passed}, which the method receives. */
        String roots(Set<String> passed) {
            StringBuilder result = new StringBuilder();
            rootLocals.forEach((name, local) -> {
                if (!passed.contains(name)) {
                    result.append(indent(1)).append("Object ").append(local)
                            .append(" = rt.root(" + frameRef + ", ").append(literal(name)).append(");\n");
                }
            });
            return result.toString();
        }

        private void constant(String text) {
            pending.append(text);
        }

        void flush(int level) {
            for (int start = 0; start < pending.length(); start += MAX_CONSTANT) {
                int end = Math.min(pending.length(), start + MAX_CONSTANT);
                code.append(indent(level)).append("out.append(").append(literal(pending.substring(start, end)))
                        .append(");\n");
            }
            pending.setLength(0);
        }

        private void statement(int level, String text) {
            flush(level);
            code.append(indent(level)).append(text).append('\n');
        }

        /**
         * Emits sibling instructions. A long list is split into helper methods of at most CHUNK
         * instructions so that no generated method approaches the JVM limit of 64 KiB of bytecode.
         */
        void children(List<RenderInstruction> list, int level) {
            int total = 0;
            for (RenderInstruction child : list) {
                total += 1 + count(child);
            }
            if (total <= CHUNK) {
                list.forEach(child -> emit(child, level));
                return;
            }
            List<RenderInstruction> group = new ArrayList<>();
            int size = 0;
            for (RenderInstruction child : list) {
                int weight = 1 + count(child);
                if (weight > CHUNK) {
                    outline(group, level);
                    group.clear();
                    size = 0;
                    emit(child, level);
                    continue;
                }
                if (size + weight > CHUNK) {
                    outline(group, level);
                    group.clear();
                    size = 0;
                }
                group.add(child);
                size += weight;
            }
            outline(group, level);
        }

        /** Emits {@code group} as its own method, passing the loop variables currently in scope. */
        private void outline(List<RenderInstruction> group, int level) {
            if (group.isEmpty()) {
                return;
            }
            flush(level);
            StringBuilder savedCode = code;
            StringBuilder savedPending = pending;
            Map<String, String> savedRoots = rootLocals;
            String savedFrame = frameRef;
            code = new StringBuilder();
            pending = new StringBuilder();
            rootLocals = new LinkedHashMap<>();
            frameRef = "frame";
            group.forEach(child -> emit(child, 1));
            flush(1);
            String body = roots() + code;
            frameRef = savedFrame;
            code = savedCode;
            pending = savedPending;
            rootLocals = savedRoots;
            Set<String> locals = new LinkedHashSet<>();
            scope.values().stream().filter(local -> local != null).sorted().forEach(locals::add);
            int id = ids++;
            StringBuilder declaration = new StringBuilder();
            StringBuilder arguments = new StringBuilder();
            for (String local : locals) {
                declaration.append(", ").append(local.startsWith("state")
                        ? "dev.harmonia.core.render.RenderFrame.IterationState " : "Object ").append(local);
                arguments.append(", ").append(local);
            }
            methods.append("  private void c").append(id)
                    .append("(CompiledRuntime rt, dev.harmonia.core.render.RenderFrame frame,")
                    .append(" dev.harmonia.api.render.RenderContext ctx, Appendable out,")
                    .append(" java.util.Map<String, dev.harmonia.api.render.SlotContent> slots")
                    .append(declaration).append(") throws java.io.IOException {\n").append(body).append("  }\n");
            code.append(indent(level)).append("c").append(id).append("(rt, " + frameRef + ", ctx, out, slots")
                    .append(arguments).append(");\n");
        }

        // ---- expressions -------------------------------------------------------------------------

        /**
         * Generates a method evaluating {@code expression} and returns the call that invokes it, or null
         * when the expression must be left to the interpreter. The call yields the value or {@code F}.
         */
        private String expression(Expression expression) {
            if (expression == null || !eligible(expression)) {
                return null;
            }
            Set<String> names = new LinkedHashSet<>();
            variables(expression, names);
            Map<String, Param> params = new LinkedHashMap<>();
            List<String> arguments = new ArrayList<>();
            for (String name : names) {
                String local;
                boolean root = false;
                TypeRef type;
                if (scope.containsKey(name)) {
                    local = scope.get(name);
                    if (local == null) {
                        return null;
                    }
                    type = localTypes.get(local);
                } else {
                    type = outerTypes.containsKey(name) ? outerTypes.get(name) : typed.roots().get(name);
                    local = rootLocals.get(name);
                    if (local == null) {
                        local = "r" + rootLocals.size();
                        rootLocals.put(name, local);
                    }
                    root = true;
                }
                params.put(name, new Param("v" + params.size(), root, type));
                arguments.add(local);
            }
            int id = ids++;
            StringBuilder body = new StringBuilder();
            String result = new ExpressionWriter(body, params).write(expression);
            methods.append("  private Object e").append(id).append("(CompiledRuntime rt");
            params.values().forEach(param -> methods.append(", Object ").append(param.name));
            methods.append(") {\n").append(body).append("    return ").append(result).append(";\n  }\n");
            return "e" + id + "(rt" + (arguments.isEmpty() ? "" : ", " + String.join(", ", arguments)) + ")";
        }

        private record Param(String name, boolean root, TypeRef type) {
        }

        private final class ExpressionWriter {
            private final StringBuilder body;
            private final Map<String, Param> params;
            /** Static type of the Java variables written so far, when known. */
            private final Map<String, TypeRef> known = new HashMap<>();
            private int temporaries;

            ExpressionWriter(StringBuilder body, Map<String, Param> params) {
                this.body = body;
                this.params = params;
            }

            private String temporary() {
                return "t" + temporaries++;
            }

            private void line(String text) {
                body.append("    ").append(text).append('\n');
            }

            String write(Expression expression) {
                if (expression instanceof Expression.Literal literal) {
                    return constantValue(literal.value());
                }
                if (expression instanceof Expression.Variable variable) {
                    Param param = params.get(variable.name());
                    if (param.root) {
                        line("if (" + param.name + " == F) return F;");
                    }
                    if (param.type != null) {
                        known.put(param.name, param.type);
                    }
                    return param.name;
                }
                if (expression instanceof Expression.Property property) {
                    String target = write(property.target());
                    String site = sites.computeIfAbsent(property.name(), name -> {
                        String field = "p" + sites.size();
                        fields.append("  private final ").append(EVALUATOR).append(".PropertySite ").append(field)
                                .append(" = new ").append(EVALUATOR).append(".PropertySite(")
                                .append(literal(name)).append(");\n");
                        return field;
                    });
                    String result = temporary();
                    TypeRef targetType = known.get(target);
                    String direct = directRead(targetType, property.name(), target);
                    String read = "rt.read(" + site + ", " + target + ")";
                    line("Object " + result + " = " + (direct == null ? read : direct + " : " + read) + ";");
                    line("if (" + result + " == F) return F;");
                    if (targetType != null) {
                        typed.types().property(targetType, property.name()).ifPresent(type -> known.put(result, type));
                    }
                    return result;
                }
                if (expression instanceof Expression.Unary unary) {
                    String operand = write(unary.operand());
                    String result = temporary();
                    line("Object " + result + " = " + (unary.operator().equals("not")
                            ? "CompiledRuntime.not(" + operand + ")"
                            : EVALUATOR + ".negate(" + operand + ")") + ";");
                    return result;
                }
                if (expression instanceof Expression.Binary binary) {
                    return binary(binary);
                }
                if (expression instanceof Expression.Elvis elvis) {
                    String left = write(elvis.left());
                    String result = temporary();
                    line("Object " + result + ";");
                    line("if (" + left + " != null) {");
                    line("  " + result + " = " + left + ";");
                    line("} else {");
                    String right = write(elvis.right());
                    line("  " + result + " = " + right + ";");
                    line("}");
                    return result;
                }
                Expression.Ternary ternary = (Expression.Ternary) expression;
                String condition = write(ternary.condition());
                String result = temporary();
                line("Object " + result + ";");
                line("if (CompiledRuntime.truthy(" + condition + ")) {");
                String whenTrue = write(ternary.whenTrue());
                line("  " + result + " = " + whenTrue + ";");
                line("} else {");
                String whenFalse = write(ternary.whenFalse());
                line("  " + result + " = " + whenFalse + ";");
                line("}");
                return result;
            }

            /**
             * The condition and direct call reading {@code property} of {@code target} when its static type is a
             * non-generic model class with a known Java member, or null. The call applies only when the runtime
             * class is exactly that class, as generated accessors are found by exact class: a subclass, null,
             * or any other value takes the accessor path, so the result is always what the interpreter gives.
             */
            private String directRead(TypeRef type, String property, String target) {
                if (!(type instanceof TypeRef.Declared declared) || !declared.arguments().isEmpty()) {
                    return null;
                }
                String member = typed.access(declared.name(), property).orElse(null);
                if (member == null) {
                    return null;
                }
                String name = declared.name();
                return target + " != null && " + target + ".getClass() == " + name + ".class ? (Object) (("
                        + name + ") " + target + ")." + member;
            }

            private String binary(Expression.Binary binary) {
                String left = write(binary.left());
                String result = temporary();
                String operator = binary.operator();
                if (operator.equals("and") || operator.equals("or")) {
                    line("Object " + result + ";");
                    line("if (" + (operator.equals("and") ? "!" : "") + "CompiledRuntime.truthy(" + left + ")) {");
                    line("  " + result + " = " + (operator.equals("and") ? "Boolean.FALSE" : "Boolean.TRUE") + ";");
                    line("} else {");
                    String right = write(binary.right());
                    line("  " + result + " = Boolean.valueOf(CompiledRuntime.truthy(" + right + "));");
                    line("}");
                    return result;
                }
                String right = write(binary.right());
                String value = switch (operator) {
                    case "+" -> EVALUATOR + ".add(" + left + ", " + right + ")";
                    case "==" -> "CompiledRuntime.equal(" + left + ", " + right + ")";
                    case "!=" -> "Boolean.valueOf(!" + EVALUATOR + ".equalValues(" + left + ", " + right + "))";
                    case "<" -> "Boolean.valueOf(" + EVALUATOR + ".lessThan(" + left + ", " + right + "))";
                    case "<=" -> "Boolean.valueOf(" + EVALUATOR + ".lessOrEqual(" + left + ", " + right + "))";
                    case ">" -> "Boolean.valueOf(" + EVALUATOR + ".greaterThan(" + left + ", " + right + "))";
                    default -> "Boolean.valueOf(" + EVALUATOR + ".greaterOrEqual(" + left + ", " + right + "))";
                };
                line("Object " + result + " = " + value + ";");
                return result;
            }

            private String constantValue(Object value) {
                if (value == null) {
                    return "null";
                }
                if (value instanceof Boolean flag) {
                    return flag ? "Boolean.TRUE" : "Boolean.FALSE";
                }
                if (value instanceof String text) {
                    return literal(text);
                }
                String key = value.toString();
                String name = decimals.get(key);
                if (name == null) {
                    name = "K" + decimals.size();
                    decimals.put(key, name);
                    fields.append("  private static final java.math.BigDecimal ").append(name)
                            .append(" = new java.math.BigDecimal(").append(literal(key)).append(");\n");
                }
                return name;
            }
        }

        /** Emits statements evaluating {@code directive} and returns a Java boolean expression for it. */
        private String truthyCode(PreparedDirective directive, int current, int which, int level) {
            String slow = "rt.test(" + current + ", " + which + ", " + frameRef + ", ctx)";
            String fast = directive.value() != null && directive.value().message() == null
                    ? expression(directive.value().expression())
                    : null;
            if (fast == null) {
                return slow;
            }
            String value = "c" + ids++;
            statement(level, "Object " + value + " = " + fast + ";");
            return "(" + value + " == F ? " + slow + " : CompiledRuntime.truthy(" + value + "))";
        }

        // ---- instructions ------------------------------------------------------------------------

        private void emit(RenderInstruction instruction, int level) {
            int current = site++;
            if (instruction instanceof RenderInstruction.Literal literal) {
                if (!Interpolator.hasExpression(literal.text())) {
                    constant(literal.text());
                } else {
                    Interpolation interpolation = prepared.interpolations().get(literal);
                    if (interpolation == null) {
                        statement(level, "rt.literal(" + current + ", " + frameRef + ", ctx, out);");
                    } else {
                        interpolatedText(interpolation, current, level);
                    }
                }
            } else if (instruction instanceof RenderInstruction.Comment comment) {
                constant(comment.text());
            } else if (instruction instanceof RenderInstruction.Doctype doctype) {
                constant(doctype.text());
            } else {
                RenderInstruction.Element element = (RenderInstruction.Element) instruction;
                PreparedElement meta = prepared.elements().get(element.target());
                if (meta != null && meta.kind() == PreparedPrograms.ElementKind.CALL
                        && meta.eachDirective() == null && meta.with() == null
                        && meta.condition() == null && meta.unless() == null) {
                    call(element, meta, current, level);
                } else if (meta != null && meta.kind() == PreparedPrograms.ElementKind.SLOT
                        && slotName(element) != null) {
                    slot(element, current, level);
                } else if (!inlinable(meta, element)) {
                    if (meta != null && meta.switchOn() != null && meta.raw() == null
                            && !switchable(element)) {
                        LOGGER.log(System.Logger.Level.INFO, path + ":" + element.target().span().startLine()
                                + ": comp:switch has more than " + CHUNK
                                + " child instructions; it stays interpreted. Split it to compile it.");
                    }
                    statement(level, "rt.interpret(" + current + ", " + frameRef + ", ctx, out, slots);");
                    site += descendants(element);
                } else if (meta.eachDirective() != null) {
                    each(element, meta, current, level);
                } else {
                    body(element, meta, current, level);
                }
            }
        }

        private static String slotName(RenderInstruction.Element element) {
            for (AttributeNode attribute : element.target().attributes()) {
                if (attribute.name().equalsIgnoreCase("name")) {
                    return attribute.value();
                }
            }
            return null;
        }

        /**
         * A slot of this template: the slots of a direct call render it with no lookup object; any other slots are
         * looked up by name, and the element's content renders when the slot is absent.
         */
        private void slot(RenderInstruction.Element element, int current, int level) {
            int id = ids++;
            String name = literal(slotName(element));
            statement(level, "if (!dev.harmonia.core.render.CompiledSlots.render(slots, " + name + ", out)) {");
            statement(level + 1, "dev.harmonia.api.render.SlotContent slot" + id + " = slots.get(" + name + ");");
            statement(level + 1, "if (slot" + id + " == null) {");
            for (RenderInstruction child : element.children()) {
                emit(child, level + 2);
            }
            flush(level + 2);
            statement(level + 1, "} else {");
            statement(level + 2, "slot" + id + ".render(out);");
            statement(level + 1, "}");
            statement(level, "}");
        }

        /**
         * A component call: parameter expressions are evaluated by generated code and the slot contents become
         * generated fragments; the contract checks and the component itself stay in the runtime.
         */
        private void call(RenderInstruction.Element element, PreparedElement meta, int current, int level) {
            List<AttributeNode> attributes = element.target().attributes();
            List<String> values = new ArrayList<>();
            List<String> names = new ArrayList<>();
            boolean any = false;
            boolean direct = true;
            for (int index = 0; index < attributes.size(); index++) {
                AttributeNode attribute = attributes.get(index);
                if (attribute.name().startsWith("comp:")) {
                    continue;
                }
                String fast = null;
                String text = attribute.value().trim();
                boolean expression = Interpolator.isSingleExpression(attribute.value());
                if (text.startsWith("${") && Interpolator.isSingleExpression(text) && index < meta.attributes().size()) {
                    PreparedValue value = meta.attributes().get(index).value();
                    fast = value == null || value.message() != null ? null : expression(value.expression());
                }
                any |= fast != null;
                values.add(fast == null ? "F" : fast);
                names.add(attribute.name());
                // A direct call needs every value: evaluated here, or a plain literal written as is.
                if (fast == null && (expression || Interpolator.hasExpression(attribute.value()))) {
                    direct = false;
                }
            }
            int start = current + 1;
            List<RenderInstruction> implicit = new ArrayList<>();
            List<Integer> implicitSites = new ArrayList<>();
            List<String> slotNames = new ArrayList<>();
            List<Integer> slotFragments = new ArrayList<>();
            for (RenderInstruction child : element.children()) {
                if (child instanceof RenderInstruction.Element fill
                        && fill.target().name().equalsIgnoreCase("comp:fill")) {
                    List<Integer> sites = new ArrayList<>();
                    int next = start + 1;
                    for (RenderInstruction inner : fill.children()) {
                        sites.add(next);
                        next += 1 + count(inner);
                    }
                    String slot = attribute(fill.target(), "slot");
                    if (slot == null || forwards(fill.children()) || slotNames.contains(slot)) {
                        direct = false;
                    }
                    slotNames.add(slot);
                    slotFragments.add(fragment(fill.children(), sites));
                } else {
                    implicit.add(child);
                    implicitSites.add(start);
                }
                start += 1 + count(child);
            }
            int implicitFragment = fragment(implicit, implicitSites);
            site = current + 1 + (start - current - 1);
            String tag = element.target().name();
            CompiledCalls.Callee callee = tag.regionMatches(true, 0, "comp:", 0, 5)
                    ? calls.callees().get(tag.substring(5)) : null;
            String arguments = direct && callee != null ? directArguments(callee.contract(), names, attributes, values) : null;
            List<String> slotValues = arguments == null ? null
                    : directSlots(callee.contract(), slotNames, slotFragments, implicit.isEmpty() ? -1 : implicitFragment,
                            !implicit.isEmpty());
            if (slotValues == null) {
                String array = "null";
                if (any) {
                    array = "pv" + ids++;
                    statement(level, "Object[] " + array + " = {" + String.join(", ", values) + "};");
                }
                statement(level, "rt.call(" + current + ", " + array + ", " + frameRef + ", ctx, out, slots);");
                return;
            }
            int id = ids++;
            int index = calleeIndexes.computeIfAbsent(callee.contract().name(), name -> calleeIndexes.size());
            String type = callee.className();
            List<String> locals = new ArrayList<>();
            List<String> checks = new ArrayList<>();
            for (int value = 0; value < values.size(); value++) {
                String local = "q" + id + "_" + value;
                locals.add(local);
                if (!values.get(value).equals("F")) {
                    statement(level, "Object " + local + " = " + values.get(value) + ";");
                    checks.add(" && " + local + " != F");
                }
            }
            statement(level, type + " c" + id + " = (" + type + ") rt.callee(" + index + ");");
            statement(level, "if (c" + id + " != null" + String.join("", checks) + ") {");
            String slotMap = "java.util.Map.of()";
            if (!slotValues.isEmpty()) {
                String slotNamesField = "SLOTS" + id;
                String fragmentsField = "FRAGMENTS" + id;
                fields.append("  private static final String[] ").append(slotNamesField).append(" = {")
                        .append(String.join(", ", slotValues.subList(0, slotValues.size() / 2))).append("};\n");
                fields.append("  private static final int[] ").append(fragmentsField).append(" = {")
                        .append(String.join(", ", slotValues.subList(slotValues.size() / 2, slotValues.size())))
                        .append("};\n");
                slotMap = "new CallSlots(" + slotNamesField + ", " + fragmentsField + ", rt, " + frameRef
                        + ", ctx, slots)";
                callSlots = true;
            }
            String directArguments = arguments;
            for (int value = 0; value < values.size(); value++) {
                directArguments = directArguments.replace("{V" + value + "}", locals.get(value));
            }
            statement(level + 1, "c" + id + ".direct(rt.calleeRuntime(" + index + "), ctx, out, " + slotMap
                    + (directArguments.isEmpty() ? "" : ", " + directArguments) + ");");
            statement(level, "} else {");
            List<String> fallback = new ArrayList<>();
            for (int value = 0; value < values.size(); value++) {
                fallback.add(values.get(value).equals("F") ? "F" : locals.get(value));
            }
            statement(level + 1, "rt.call(" + current + ", " + (any ? "new Object[] {" + String.join(", ", fallback) + "}" : "null")
                    + ", " + frameRef + ", ctx, out, slots);");
            statement(level, "}");
        }

        /**
         * The parameter values of a direct call in contract order, with {@code {Vn}} standing for the value of the
         * n-th attribute, or null when the call is not statically valid and must keep the runtime path, which reports
         * the error or applies the rules this does not reproduce.
         */
        private String directArguments(
                ComponentContract contract, List<String> names, List<AttributeNode> attributes, List<String> values) {
            // Values are passed as Java arguments, and a method takes at most 255.
            if (new java.util.HashSet<>(names).size() != names.size() || contract.parameters().size() > MAX_ARGUMENTS) {
                return null;
            }
            List<String> result = new ArrayList<>();
            for (ParameterContract parameter : contract.parameters()) {
                int position = names.indexOf(parameter.name());
                if (position >= 0) {
                    if (values.get(position).equals("F")) {
                        result.add(literal(literalValue(attributes, parameter.name())));
                    } else {
                        result.add("{V" + position + "}");
                    }
                } else if (parameter.defaultKind() == ParameterContract.DefaultKind.LITERAL) {
                    String value = parameter.defaultValue().orElse(null);
                    try {
                        ComponentRenderer.literal(value, parameter.typeSignature());
                    } catch (RuntimeException invalid) {
                        return null;
                    }
                    String name = "DEFAULT" + ids++;
                    fields.append("  private static final Object ").append(name)
                            .append(" = CompiledRuntime.parameterDefault(").append(literal(value)).append(", ")
                            .append(literal(parameter.typeSignature())).append(");\n");
                    result.add(name);
                } else if (parameter.defaultKind() == ParameterContract.DefaultKind.NULL) {
                    result.add("null");
                } else {
                    // Required and missing is an error; optional without default leaves the name to the context.
                    return null;
                }
            }
            for (String name : names) {
                if (contract.parameters().stream().noneMatch(parameter -> parameter.name().equals(name))) {
                    return null;
                }
            }
            return String.join(", ", result);
        }

        private static String literalValue(List<AttributeNode> attributes, String name) {
            for (AttributeNode attribute : attributes) {
                if (attribute.name().equals(name)) {
                    return attribute.value();
                }
            }
            throw new IllegalStateException(name);
        }

        /**
         * The slot names, then for each the index of the fragment rendering it ({@code -1} for empty content), of a
         * direct call, or null when the slots are not statically valid.
         */
        private static List<String> directSlots(
                ComponentContract contract, List<String> fills, List<Integer> fragments, int implicitFragment,
                boolean hasImplicit) {
            List<String> names = new ArrayList<>(fills);
            List<Integer> contents = new ArrayList<>(fragments);
            Set<String> declared = new java.util.HashSet<>();
            contract.slots().forEach(slot -> declared.add(slot.name()));
            for (String fill : fills) {
                if (!fill.equals("children") && !declared.contains(fill)) {
                    return null;
                }
            }
            if (hasImplicit) {
                String slot = declared.contains("default") ? "default" : "children";
                if (names.contains(slot)) {
                    return null;
                }
                names.add(slot);
                contents.add(implicitFragment);
            }
            for (SlotContract slot : contract.slots()) {
                if (slot.required() && !names.contains(slot.name())) {
                    return null;
                }
            }
            List<String> result = new ArrayList<>();
            names.forEach(name -> result.add(literal(name)));
            for (int content : contents) {
                result.add(Integer.toString(content));
            }
            return result;
        }

        private static String attribute(ElementNode element, String name) {
            for (AttributeNode attribute : element.attributes()) {
                if (attribute.name().equalsIgnoreCase(name)) {
                    return attribute.value();
                }
            }
            return null;
        }

        /** Whether a fill only forwards a slot the caller received, which the runtime resolves. */
        private static boolean forwards(List<RenderInstruction> children) {
            RenderInstruction.Element forwarded = null;
            for (RenderInstruction instruction : children) {
                if (instruction instanceof RenderInstruction.Literal literal && literal.text().isBlank()) continue;
                if (forwarded != null || !(instruction instanceof RenderInstruction.Element element)
                        || !element.target().name().equalsIgnoreCase("comp:slot")) {
                    return false;
                }
                forwarded = element;
            }
            return forwarded != null;
        }

        private static int count(RenderInstruction instruction) {
            return instruction instanceof RenderInstruction.Element element ? descendants(element) : 0;
        }

        /**
         * Generates the method that renders {@code list}, whose instructions start at {@code starts}, and returns its
         * index, or -1 for an empty list.
         */
        private int fragment(List<RenderInstruction> list, List<Integer> starts) {
            if (list.isEmpty()) {
                return -1;
            }
            StringBuilder savedCode = code;
            StringBuilder savedPending = pending;
            Map<String, String> savedScope = scope;
            Map<String, String> savedRoots = rootLocals;
            Map<String, TypeRef> savedOuterTypes = outerTypes;
            String savedFrame = frameRef;
            int savedSite = site;
            frameRef = "frame";
            Map<String, TypeRef> visible = new HashMap<>(outerTypes);
            scope.forEach((name, local) -> visible.put(name, local == null ? null : localTypes.get(local)));
            outerTypes = visible;
            code = new StringBuilder();
            pending = new StringBuilder();
            scope = new HashMap<>();
            rootLocals = new LinkedHashMap<>();
            for (int index = 0; index < list.size(); index++) {
                site = starts.get(index);
                emit(list.get(index), 1);
            }
            flush(1);
            String body = roots() + code;
            frameRef = savedFrame;
            code = savedCode;
            pending = savedPending;
            scope = savedScope;
            rootLocals = savedRoots;
            outerTypes = savedOuterTypes;
            site = savedSite;
            int index = fragmentSites.size();
            fragmentSites.add(starts.get(0));
            fragmentLengths.add(list.size());
            methods.append("  private void f").append(index)
                    .append("(CompiledRuntime rt, dev.harmonia.core.render.RenderFrame frame,")
                    .append(" dev.harmonia.api.render.RenderContext ctx, Appendable out,")
                    .append(" java.util.Map<String, dev.harmonia.api.render.SlotContent> slots)")
                    .append(" throws java.io.IOException {\n").append(body).append("  }\n");
            return index;
        }

        /** The slots of this class's direct calls: the caller's state, once per call, and its fragments by index. */
        String callSlotsMember() {
            if (!callSlots) {
                return "";
            }
            return "  private final class CallSlots extends dev.harmonia.core.render.CompiledSlots {\n"
                    + "    private final CompiledRuntime rt;\n"
                    + "    private final dev.harmonia.core.render.RenderFrame frame;\n"
                    + "    private final dev.harmonia.api.render.RenderContext ctx;\n"
                    + "    private final java.util.Map<String, dev.harmonia.api.render.SlotContent> slots;\n"
                    + "    CallSlots(String[] names, int[] fragments, CompiledRuntime rt,"
                    + " dev.harmonia.core.render.RenderFrame frame, dev.harmonia.api.render.RenderContext ctx,"
                    + " java.util.Map<String, dev.harmonia.api.render.SlotContent> slots) {\n"
                    + "      super(names, fragments);\n"
                    + "      this.rt = rt;\n      this.frame = frame;\n      this.ctx = ctx;\n      this.slots = slots;\n"
                    + "    }\n"
                    + "    @Override\n"
                    + "    protected void renderFragment(int index, Appendable out) throws java.io.IOException {\n"
                    + "      fragment(index, rt, frame, ctx, out, slots);\n"
                    + "    }\n"
                    + "  }\n";
        }

        String fragmentMembers() {
            if (fragmentSites.isEmpty()) {
                return "";
            }
            StringBuilder result = new StringBuilder();
            result.append("  public int fragmentCount() { return ").append(fragmentSites.size()).append("; }\n");
            result.append("  public int fragmentSite(int index) { return ").append(table(fragmentSites)).append("[index]; }\n");
            result.append("  public int fragmentLength(int index) { return ").append(table(fragmentLengths))
                    .append("[index]; }\n");
            result.append("  @Override\n  protected void fragment(int index, CompiledRuntime rt,")
                    .append(" dev.harmonia.core.render.RenderFrame frame, dev.harmonia.api.render.RenderContext ctx,")
                    .append(" Appendable out, java.util.Map<String, dev.harmonia.api.render.SlotContent> slots)")
                    .append(" throws java.io.IOException {\n    switch (index) {\n");
            for (int index = 0; index < fragmentSites.size(); index++) {
                result.append("      case ").append(index).append(" -> f").append(index)
                        .append("(rt, frame, ctx, out, slots);\n");
            }
            return result.append("      default -> throw new IndexOutOfBoundsException(index);\n    }\n  }\n").toString();
        }

        private static String table(List<Integer> values) {
            StringBuilder result = new StringBuilder("new int[] {");
            for (int index = 0; index < values.size(); index++) {
                result.append(index == 0 ? "" : ", ").append(values.get(index));
            }
            return result.append('}').toString();
        }

        /** The local holding the value of the part {@link #interpolationValue} last wrote, or {@code null}. */
        private String lastValue = "null";

        private void interpolatedText(Interpolation interpolation, int current, int level) {
            List<InterpolationPart> parts = interpolation.parts();
            for (int index = 0; index < parts.size(); index++) {
                if (parts.get(index) instanceof InterpolationText text) {
                    constant(text.text());
                } else {
                    String value = interpolationValue((InterpolationValue) parts.get(index), current, -1, index, level);
                    statement(level, "CompiledRuntime.appendText(out, " + lastValue + ", " + value + ");");
                }
            }
        }

        /** Emits statements computing one interpolation part and returns the variable holding its text. */
        private String interpolationValue(
                InterpolationValue part, int current, int attribute, int index, int level) {
            String slow = "rt.part(" + current + ", " + attribute + ", " + index + ", " + frameRef + ", ctx)";
            String fast = part.value().message() == null ? expression(part.value().expression()) : null;
            String text = "s" + ids++;
            lastValue = "null";
            if (fast == null) {
                statement(level, "String " + text + " = " + slow + ";");
                return text;
            }
            String value = "p" + ids++;
            // A URL is checked and encoded: its text is not the value's, so it is always escaped.
            lastValue = part.url() ? "null" : value;
            String rendered = part.url()
                    ? "dev.harmonia.core.render.Escapers.url(CompiledRuntime.string(" + value + "))"
                    : "CompiledRuntime.string(" + value + ")";
            statement(level, "Object " + value + " = " + fast + ";");
            statement(level, "String " + text + " = " + value + " == F ? " + slow + " : " + rendered + ";");
            return text;
        }

        private void each(RenderInstruction.Element element, PreparedElement meta, int current, int level) {
            int id = ids++;
            EachSpec specification = meta.each() != null
                    ? meta.each()
                    : preparation.each(meta.eachDirective().attribute(), false);
            String fast = specification.expression() != null ? expression(specification.expression()) : null;
            if (fast == null) {
                statement(level, "java.util.List<?> items" + id + " = rt.eachValues(" + current + ", " + frameRef + ", ctx);");
            } else {
                statement(level, "Object source" + id + " = " + fast + ";");
                statement(level, "java.util.List<?> items" + id + " = source" + id + " == F ? rt.eachValues("
                        + current + ", " + frameRef + ", ctx) : rt.iterable(source" + id + ");");
            }
            statement(level, "int count" + id + " = items" + id + ".size();");
            statement(level, "try (dev.harmonia.core.render.RenderFrame.IterationScope scope" + id
                    + " = rt.pushEach(" + current + ", " + frameRef + ")) {");
            statement(level + 1, "for (int index" + id + " = 0; index" + id + " < count" + id + "; index"
                    + id + "++) {");
            statement(level + 2, "Object item" + id + " = items" + id + ".get(index" + id + ");");
            // The body is generated first: the loop state is only built for each item when the body's code
            // reads it. Otherwise the frame builds it if an interpreted expression looks it up.
            StringBuilder outer = code;
            code = new StringBuilder();
            Map<String, String> saved = new HashMap<>(scope);
            String state = specification.state();
            if (state != null && state.equals(specification.item())) {
                scope.put(state, null);
            } else {
                scope.put(specification.item(), "item" + id);
                TypeRef source = specification.expression() == null ? null : staticType(specification.expression());
                if (source != null) {
                    typed.types().iterationElement(source).ifPresent(type -> localTypes.put("item" + id, type));
                }
                if (state != null) {
                    scope.put(state, "state" + id);
                }
            }
            body(element, meta, current, level + 2);
            flush(level + 2);
            String loopBody = code.toString();
            code = outer;
            scope.clear();
            scope.putAll(saved);
            if (java.util.regex.Pattern.compile("\\bstate" + id + "\\b").matcher(loopBody).find()) {
                statement(level + 2, "dev.harmonia.core.render.RenderFrame.IterationState state" + id
                        + " = rt.state(index" + id + ", count" + id + ");");
                statement(level + 2, "scope" + id + ".set(item" + id + ", state" + id + ");");
            } else {
                statement(level + 2, "scope" + id + ".set(item" + id + ", index" + id + ", count" + id + ");");
            }
            code.append(loopBody);
            statement(level + 1, "}");
            statement(level, "}");
        }

        private void body(RenderInstruction.Element element, PreparedElement meta, int current, int level) {
            if (meta.with() == null) {
                guardedBody(element, meta, current, level);
                return;
            }
            // Bindings are evaluated from left to right; each one is visible to the next.
            int id = ids++;
            RenderPreparation.WithSpec specification = preparation.with(meta.with().attribute());
            int count = specification.names().length;
            Map<String, String> saved = new HashMap<>(scope);
            statement(level, "dev.harmonia.core.render.RenderFrame.WithScope with" + id + " = rt.openWith("
                    + current + ", " + frameRef + ");");
            statement(level, "try {");
            for (int index = 0; index < count; index++) {
                String local = "w" + id + "x" + index;
                String slow = "rt.withValue(" + current + ", " + index + ", " + frameRef + ", ctx)";
                String fast = specification.expressions()[index] == null
                        ? null : expression(specification.expressions()[index]);
                if (fast == null) {
                    statement(level + 1, "Object " + local + " = " + slow + ";");
                } else {
                    statement(level + 1, "Object " + local + " = " + fast + ";");
                    statement(level + 1, "if (" + local + " == F) {");
                    statement(level + 2, local + " = " + slow + ";");
                    statement(level + 1, "}");
                }
                statement(level + 1, "with" + id + ".set(" + index + ", " + local + ");");
                TypeRef type = specification.expressions()[index] == null
                        ? null : staticType(specification.expressions()[index]);
                if (type != null) {
                    localTypes.put(local, type);
                }
                scope.put(specification.names()[index], local);
            }
            guardedBody(element, meta, current, level + 1);
            flush(level + 1);
            scope.clear();
            scope.putAll(saved);
            statement(level, "} finally {");
            statement(level + 1, "with" + id + ".close();");
            statement(level, "}");
        }

        private void guardedBody(RenderInstruction.Element element, PreparedElement meta, int current, int level) {
            boolean guarded = meta.condition() != null || meta.unless() != null;
            int inner = level;
            if (guarded) {
                String ok = "ok" + ids++;
                if (meta.condition() != null) {
                    statement(level, "boolean " + ok + " = " + truthyCode(meta.condition(), current, 0, level) + ";");
                    if (meta.unless() != null) {
                        statement(level, "if (" + ok + ") {");
                        String unless = truthyCode(meta.unless(), current, 1, level + 1);
                        statement(level + 1, ok + " = !" + unless + ";");
                        statement(level, "}");
                    }
                } else {
                    statement(level, "boolean " + ok + " = !" + truthyCode(meta.unless(), current, 1, level) + ";");
                }
                statement(level, "if (" + ok + ") {");
                inner = level + 1;
            }
            if (meta.kind() == PreparedPrograms.ElementKind.BLOCK) {
                content(element, meta, current, inner);
            } else {
                tagged(element, meta, current, inner);
            }
            if (guarded) {
                flush(inner);
                statement(level, "}");
            }
        }

        private void content(RenderInstruction.Element element, PreparedElement meta, int current, int level) {
            if (meta.switchOn() == null) {
                children(element.children(), level);
                return;
            }
            int id = ids++;
            List<RenderInstruction> list = element.children();
            int[] sites = new int[list.size()];
            int position = site;
            for (int index = 0; index < sites.length; index++) {
                sites[index] = position;
                position += 1 + count(list.get(index));
            }
            statement(level, "Object selected" + id + " = " + valueOrSlow(
                    meta.switchOn(), "rt.selector(" + current + ", " + frameRef + ", ctx)", level) + ";");
            statement(level, "int chosen" + id + " = -1;");
            int fallback = -1;
            for (int index = 0; index < sites.length; index++) {
                if (!(list.get(index) instanceof RenderInstruction.Element child)) continue;
                PreparedElement branch = prepared.elements().get(child.target());
                if (branch == null || branch.branch() == null) continue;
                if (branch.branch().attribute().value().trim().equals("*")) {
                    fallback = sites[index];
                    continue;
                }
                statement(level, "if (chosen" + id + " < 0) {");
                String candidate = valueOrSlow(
                        branch.branch(), "rt.branch(" + sites[index] + ", " + frameRef + ", ctx)", level + 1);
                statement(level + 1, "if (CompiledRuntime.sameValue(selected" + id + ", " + candidate + ")) {");
                statement(level + 2, "chosen" + id + " = " + sites[index] + ";");
                statement(level + 1, "}");
                statement(level, "}");
            }
            if (fallback >= 0) {
                statement(level, "if (chosen" + id + " < 0) chosen" + id + " = " + fallback + ";");
            }
            for (int index = 0; index < sites.length; index++) {
                RenderInstruction child = list.get(index);
                PreparedElement branch = child instanceof RenderInstruction.Element candidate
                        ? prepared.elements().get(candidate.target())
                        : null;
                if (branch != null && branch.branch() != null) {
                    statement(level, "if (chosen" + id + " == " + sites[index] + ") {");
                    emit(child, level + 1);
                    flush(level + 1);
                    statement(level, "}");
                } else {
                    emit(child, level);
                }
            }
        }

        /** Emits the statements computing a directive value, using generated code when it is available. */
        private String valueOrSlow(PreparedDirective directive, String slow, int level) {
            String fast = directive.value() != null && directive.value().message() == null
                    ? expression(directive.value().expression())
                    : null;
            if (fast == null) {
                return slow;
            }
            String name = "v" + ids++;
            statement(level, "Object " + name + " = " + fast + ";");
            statement(level, "if (" + name + " == F) " + name + " = " + slow + ";");
            return name;
        }

        private void tagged(RenderInstruction.Element element, PreparedElement meta, int current, int inner) {
            ElementNode target = element.target();
            if (isStatic(target)) {
                constant(staticStart(target, meta));
            } else {
                if (!dynamicStart(target, meta, current, inner)) {
                    statement(inner, "rt.startTag(" + current + ", " + frameRef + ", ctx, out);");
                }
            }
            int childSite = site;
            if (!target.voidElement()) {
                if (meta.text() != null) {
                    textDirective(meta.text(), "text", "Escapers.text", current, inner);
                    site += descendants(element);
                } else if (meta.utext() != null) {
                    textDirective(meta.utext(), "utext", null, current, inner);
                    site += descendants(element);
                } else {
                    content(element, meta, current, inner);
                }
                constant("</" + target.name() + ">");
            } else {
                site = childSite + descendants(element);
            }
        }

        private void textDirective(PreparedDirective directive, String method, String escaper, int current, int level) {
            String slow = "rt." + method + "(" + current + ", " + frameRef + ", ctx, out);";
            String fast = directive.value() != null && directive.value().message() == null
                    ? expression(directive.value().expression())
                    : null;
            if (fast == null) {
                statement(level, slow);
                return;
            }
            String value = "x" + ids++;
            statement(level, "Object " + value + " = " + fast + ";");
            String rendered = "CompiledRuntime.string(" + value + ")";
            statement(level, "if (" + value + " == F) {");
            statement(level + 1, slow);
            statement(level, "} else {");
            statement(level + 1, escaper == null
                    ? "out.append(" + rendered + ");"
                    : "CompiledRuntime.appendText(out, " + value + ");");
            statement(level, "}");
        }

        /**
         * Inlines a start tag whose attribute names are all distinct and whose class list is simple; any
         * other shape is left to {@link StartTagWriter}, which handles duplicates and merging.
         */
        private boolean dynamicStart(ElementNode element, PreparedElement meta, int current, int level) {
            List<AttributeNode> attributes = element.attributes();
            Set<String> keys = new HashSet<>();
            Set<String> tokens = new LinkedHashSet<>();
            List<String> staticTokens = new ArrayList<>();
            int classAttribute = -1;
            List<Integer> classFlags = new ArrayList<>();
            for (int index = 0; index < attributes.size(); index++) {
                AttributeNode attribute = attributes.get(index);
                String name = attribute.name().toLowerCase(Locale.ROOT);
                if (name.startsWith("comp:attr-")) {
                    String key = name.substring("comp:attr-".length());
                    if (key.equals("class") || !keys.add(key)) {
                        return false;
                    }
                } else if (name.startsWith("comp:class-")) {
                    if (!tokens.add(attribute.name().substring("comp:class-".length()))) {
                        return false;
                    }
                    classFlags.add(index);
                } else if (name.startsWith("comp:")) {
                    if (!STRUCTURAL.contains(name)) {
                        return false;
                    }
                } else if (name.equals("class")) {
                    if (!keys.add(name) || Interpolator.hasExpression(attribute.value()) || attribute.quote() == 0
                            || !classFlags.isEmpty()) {
                        return false;
                    }
                    for (String token : attribute.value().trim().split("\\s+")) {
                        if (!token.isEmpty()) {
                            if (!tokens.add(token)) {
                                return false;
                            }
                            staticTokens.add(token);
                        }
                    }
                    if (staticTokens.isEmpty()) {
                        return false;
                    }
                    classAttribute = index;
                } else {
                    if (!keys.add(name) || (attribute.quote() == 0 && Interpolator.hasExpression(attribute.value()))) {
                        return false;
                    }
                }
            }
            if (classAttribute < 0 && !classFlags.isEmpty() && !keys.add("class")) {
                return false;
            }
            int id = ids++;
            // comp:attr-* attributes whose value the generated code evaluates: d<id>_<index> holds it.
            Set<Integer> attributeValues = new HashSet<>();
            for (int index = 0; index < attributes.size(); index++) {
                AttributeNode attribute = attributes.get(index);
                String name = attribute.name().toLowerCase(Locale.ROOT);
                if (name.startsWith("comp:attr-")) {
                    String slow = "rt.dynamicAttr(" + current + ", " + index + ", " + frameRef + ", ctx)";
                    String fast = attribute.value().trim().startsWith("@{") ? null : attributeExpression(attribute);
                    if (fast == null) {
                        statement(level, "String a" + id + "_" + index + " = " + slow + ";");
                    } else {
                        attributeValues.add(index);
                        statement(level, "Object d" + id + "_" + index + " = " + fast + ";");
                        statement(level, "String a" + id + "_" + index + " = d" + id + "_" + index + " == F ? "
                                + slow + " : CompiledRuntime.attributeValue(d" + id + "_" + index + ");");
                    }
                } else if (name.startsWith("comp:class-")) {
                    String slow = "rt.flag(" + current + ", " + index + ", " + frameRef + ", ctx)";
                    String fast = attributeExpression(attribute);
                    if (fast == null) {
                        statement(level, "boolean f" + id + "_" + index + " = " + slow + ";");
                    } else {
                        statement(level, "Object d" + id + "_" + index + " = " + fast + ";");
                        statement(level, "boolean f" + id + "_" + index + " = d" + id + "_" + index + " == F ? "
                                + slow + " : CompiledRuntime.truthy(d" + id + "_" + index + ");");
                    }
                } else if (!name.startsWith("comp:") && Interpolator.hasExpression(attribute.value())) {
                    interpolatedAttribute(meta, attribute, current, index, "a" + id + "_" + index, level);
                }
            }
            constant("<" + element.name());
            for (int index = 0; index < attributes.size(); index++) {
                AttributeNode attribute = attributes.get(index);
                String name = attribute.name().toLowerCase(Locale.ROOT);
                String local = "a" + id + "_" + index;
                if (name.startsWith("comp:attr-")) {
                    statement(level, "if (" + local + " != null) {");
                    constant(" " + attribute.name().substring("comp:attr-".length()) + "=\"");
                    flush(level + 1);
                    statement(level + 1, attributeValues.contains(index)
                            ? "CompiledRuntime.appendAttribute(out, d" + id + "_" + index + ", " + local + ");"
                            : "dev.harmonia.core.render.Escapers.appendAttribute(out, " + local + ", '\"');");
                    constant("\"");
                    flush(level + 1);
                    statement(level, "}");
                } else if (name.startsWith("comp:")) {
                    continue;
                } else if (index == classAttribute) {
                    constant(" class=\"" + Escapers.attribute(String.join(" ", staticTokens), '"'));
                    for (int flagIndex : classFlags) {
                        statement(level, "if (f" + id + "_" + flagIndex + ") {");
                        constant(" " + Escapers.attribute(
                                attributes.get(flagIndex).name().substring("comp:class-".length()), '"'));
                        flush(level + 1);
                        statement(level, "}");
                    }
                    constant("\"");
                } else if (Interpolator.hasExpression(attribute.value())) {
                    constant(" " + attribute.name() + "=\"");
                    statement(level, "dev.harmonia.core.render.Escapers.appendAttribute(out, " + local + ", '\"');");
                    constant("\"");
                } else {
                    constant(" " + attribute.name());
                    if (attribute.quote() != 0) {
                        constant("=\"" + Escapers.attribute(attribute.value(), '"') + "\"");
                    }
                }
            }
            if (classAttribute < 0 && !classFlags.isEmpty()) {
                StringBuilder any = new StringBuilder();
                for (int flagIndex : classFlags) {
                    any.append(any.length() == 0 ? "" : " || ").append("f").append(id).append('_').append(flagIndex);
                }
                statement(level, "if (" + any + ") {");
                constant(" class=\"");
                flush(level + 1);
                statement(level + 1, "boolean sep" + id + " = false;");
                for (int flagIndex : classFlags) {
                    statement(level + 1, "if (f" + id + "_" + flagIndex + ") {");
                    statement(level + 2, "if (sep" + id + ") out.append(' ');");
                    statement(level + 2, "sep" + id + " = true;");
                    constant(Escapers.attribute(attributes.get(flagIndex).name().substring("comp:class-".length()), '"'));
                    flush(level + 2);
                    statement(level + 1, "}");
                }
                constant("\"");
                flush(level + 1);
                statement(level, "}");
            }
            constant(">");
            return true;
        }

        /** The compiled call for the value of a {@code comp:} attribute, or null when it is interpreted. */
        private String attributeExpression(AttributeNode attribute) {
            PreparedAttribute prepared = this.prepared.attributes().get(attribute);
            return prepared == null || prepared.value() == null || prepared.value().message() != null
                    ? null
                    : expression(prepared.value().expression());
        }

        /** Emits the statements declaring {@code local}, the unescaped text of an interpolated attribute. */
        private void interpolatedAttribute(
                PreparedElement meta, AttributeNode attribute, int current, int index, String local, int level) {
            Interpolation interpolation = meta.attributes().get(index).interpolation();
            if (interpolation == null) {
                statement(level, "String " + local + " = rt.attr(" + current + ", " + index + ", " + frameRef + ", ctx);");
                return;
            }
            StringBuilder concatenation = new StringBuilder();
            List<InterpolationPart> parts = interpolation.parts();
            for (int part = 0; part < parts.size(); part++) {
                String piece = parts.get(part) instanceof InterpolationText text
                        ? literal(text.text())
                        : interpolationValue((InterpolationValue) parts.get(part), current, index, part, level);
                concatenation.append(concatenation.length() == 0 ? "" : " + ").append(piece);
            }
            statement(level, "String " + local + " = \"\" + " + concatenation + ";");
        }

        private static boolean inlinable(PreparedElement meta, RenderInstruction.Element element) {
            return meta != null
                    && (meta.switchOn() == null || switchable(element))
                    && (meta.kind() == PreparedPrograms.ElementKind.PLAIN
                            || meta.kind() == PreparedPrograms.ElementKind.BLOCK)
                    && meta.raw() == null;
        }

        /** A switch is compiled when its children stay in one method, so the chosen case is a plain local. */
        private static boolean switchable(RenderInstruction.Element element) {
            int total = 0;
            for (RenderInstruction child : element.children()) {
                total += 1 + count(child);
            }
            return total <= CHUNK;
        }

        private static boolean isStatic(ElementNode element) {
            for (AttributeNode attribute : element.attributes()) {
                String name = attribute.name().toLowerCase(Locale.ROOT);
                if (name.startsWith("comp:") ? !STRUCTURAL.contains(name) : Interpolator.hasExpression(attribute.value())) {
                    return false;
                }
            }
            return true;
        }

        private String staticStart(ElementNode element, PreparedElement meta) {
            StringBuilder start = new StringBuilder();
            try {
                tags.writeStart(element, meta, new RenderFrame(Map.of()), RenderContext.strict(Map.of()), start);
            } catch (IOException exception) {
                throw new java.io.UncheckedIOException(exception);
            }
            return start.toString();
        }

        private static int descendants(RenderInstruction.Element element) {
            List<RenderInstruction> all = new ArrayList<>();
            CompiledRuntime.sites(element.children(), all);
            return all.size();
        }
    }
}
