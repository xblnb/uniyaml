package com.uniyaml.core.contract;

/** Question asked to the game to verify a contract. */
public interface Oracle {

    Result probe(String typeId, java.util.Map<String, Object> document);

    record Result(boolean accepted, String error) {

        public static Result ok() {
            return new Result(true, null);
        }

        public static Result fail(String error) {
            return new Result(false, error == null ? "" : error);
        }
    }
}
