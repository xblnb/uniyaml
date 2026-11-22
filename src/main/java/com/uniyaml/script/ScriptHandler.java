package com.uniyaml.script;

import java.nio.file.Path;

import com.uniyaml.core.Instruction;

/** Compiles one directive. */
public interface ScriptHandler {

    String id();

    void run(ScriptContext context, Instruction instruction) throws Exception;
}
