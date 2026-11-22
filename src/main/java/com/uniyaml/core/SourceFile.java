package com.uniyaml.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** A script file and its text. */
public record SourceFile(Path path, String text) {

    public SourceFile {
        if (text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
    }

    public static SourceFile read(Path path) throws IOException {
        return new SourceFile(path, Files.readString(path, StandardCharsets.UTF_8));
    }

    public String line(int line) {
        Optional<String> found = text.lines().skip(Math.max(0, line - 1L)).findFirst();
        return found.orElse("").replace("\r", "");
    }
}
