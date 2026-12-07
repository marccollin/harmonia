package dev.harmonia.core.ast.expression;

import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Objects;

/** Source-located expression tree evaluated against the current render frame. */
public sealed interface Expression permits Expression.Literal, Expression.Variable, Expression.Property,
        Expression.Index, Expression.Call, Expression.Unary, Expression.Binary, Expression.Elvis,
        Expression.Ternary, Expression.Url {
    SourceSpan span();

    record Literal(Object value, SourceSpan span) implements Expression {
        public Literal {
            Objects.requireNonNull(span, "span");
        }
    }

    record Variable(String name, SourceSpan span) implements Expression {
        public Variable {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(span, "span");
        }
    }

    record Property(Expression target, String name, SourceSpan span) implements Expression {
        public Property {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(span, "span");
        }
    }

    record Index(Expression target, Expression index, SourceSpan span) implements Expression {
        public Index {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(index, "index");
            Objects.requireNonNull(span, "span");
        }
    }

    record Call(Expression target, List<Expression> arguments, SourceSpan span) implements Expression {
        public Call {
            Objects.requireNonNull(target, "target");
            arguments = List.copyOf(arguments);
            Objects.requireNonNull(span, "span");
        }
    }

    record Unary(String operator, Expression operand, SourceSpan span) implements Expression {
        public Unary {
            Objects.requireNonNull(operator, "operator");
            Objects.requireNonNull(operand, "operand");
            Objects.requireNonNull(span, "span");
        }
    }

    record Binary(String operator, Expression left, Expression right, SourceSpan span) implements Expression {
        public Binary {
            Objects.requireNonNull(operator, "operator");
            Objects.requireNonNull(left, "left");
            Objects.requireNonNull(right, "right");
            Objects.requireNonNull(span, "span");
        }
    }

    record Elvis(Expression left, Expression right, SourceSpan span) implements Expression {
        public Elvis {
            Objects.requireNonNull(left, "left");
            Objects.requireNonNull(right, "right");
            Objects.requireNonNull(span, "span");
        }
    }

    record Ternary(Expression condition, Expression whenTrue, Expression whenFalse, SourceSpan span)
            implements Expression {
        public Ternary {
            Objects.requireNonNull(condition, "condition");
            Objects.requireNonNull(whenTrue, "whenTrue");
            Objects.requireNonNull(whenFalse, "whenFalse");
            Objects.requireNonNull(span, "span");
        }
    }

    record Url(Expression value, SourceSpan span) implements Expression {
        public Url {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(span, "span");
        }
    }
}
