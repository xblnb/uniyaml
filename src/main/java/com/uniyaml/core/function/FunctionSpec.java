package com.uniyaml.core.function;

import java.util.List;
import java.util.stream.Collectors;

import com.uniyaml.core.Docs;

/**
 * One compile-time function: a name, typed parameters, a return type and a pure implementation.
 *
 * <p>Every function here must be **pure and total**: same arguments, same result, no I/O, no game
 * state, no time, no randomness. The compiler evaluates calls while the user types and the result
 * must be byte-identical on every machine, otherwise the "one script set, same datapack
 * everywhere" guarantee (docs/loaders.md) breaks.
 */
public record FunctionSpec(String name, List<ParamSpec> params, ValueType returns,
                           String docZh, String docEn, Impl impl) {

    /** A pure implementation; throwing {@link IllegalArgumentException} becomes a diagnostic. */
    public interface Impl {
        Object apply(List<Object> args);
    }

    /** {@code "ring(radius: int 1..16, symbol: string)"}, for hover and error hints. */
    public String signature() {
        return name + "(" + params.stream().map(ParamSpec::describe)
                .collect(Collectors.joining(", ")) + ")";
    }

    public String doc() {
        return Docs.fmt(docZh, docEn);
    }

    /** How many arguments the signature requires at minimum. */
    public int requiredCount() {
        return (int) params.stream().filter(ParamSpec::required).count();
    }
}
