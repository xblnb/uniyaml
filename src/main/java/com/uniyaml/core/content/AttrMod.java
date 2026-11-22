package com.uniyaml.core.content;

import java.util.ArrayList;
import java.util.List;

/** Attribute modifier shorthand. */
public record AttrMod(String attribute, double amount, String operation, String slot) {

    public static final List<String> OPERATIONS = List.of(
            "add_value", "add_multiplied_base", "add_multiplied_total");

    public static final List<String> SLOTS = List.of(
            "any", "hand", "mainhand", "offhand", "head", "chest", "legs", "feet", "body");

    public static List<AttrMod> empty() {
        return new ArrayList<>();
    }
}
