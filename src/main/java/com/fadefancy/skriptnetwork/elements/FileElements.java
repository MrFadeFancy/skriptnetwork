package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Files;

/**
 * Registers syntax elements related to file manipulation within the Skript
 * environment.
 * Contains effects for creating, writing, deleting, and an expression for
 * reading files.
 */
public class FileElements {

    static {
        // Syntax implementations for file interactions
        Skript.registerEffect(EffDeleteFile.class, "delete network file %string%");
        Skript.registerEffect(EffCreateFile.class, "create network file %string%");
        Skript.registerEffect(EffWriteToFile.class, "write %string% to network file %string%");
        Skript.registerExpression(ExprReadFile.class, String.class, ExpressionType.SIMPLE,
                "content of network file %string%");
    }

    /**
     * Effect to create a network file if it does not already exist.
     * Also automatically generates parent directories if needed.
     */
    public static class EffCreateFile extends Effect {
        private Expression<String> filePath;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            filePath = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String path = filePath.getSingle(e);
            if (path != null) {
                try {
                    File f = new File(path);
                    if (!f.exists()) {
                        if (f.getParentFile() != null) {
                            f.getParentFile().mkdirs();
                        }
                        f.createNewFile();
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "create file " + filePath.toString(e, debug);
        }
    }

    /**
     * Effect to append or write string contents to a specific file.
     */
    public static class EffWriteToFile extends Effect {
        private Expression<String> content;
        private Expression<String> filePath;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            content = (Expression<String>) exprs[0];
            filePath = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String c = content.getSingle(e);
            String path = filePath.getSingle(e);
            // Open FileWriter in append mode (true)
            if (c != null && path != null) {
                try (FileWriter fw = new FileWriter(path, true);
                        PrintWriter out = new PrintWriter(fw)) {
                    out.println(c);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "write to file " + filePath.toString(e, debug);
        }
    }

    /**
     * Expression to read the text contents of a specified file.
     * Returns parsing as a single multiline string.
     */
    public static class ExprReadFile extends ch.njol.skript.lang.util.SimpleExpression<String> {
        private Expression<String> filePath;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            filePath = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable String[] get(Event e) {
            String path = filePath.getSingle(e);
            if (path != null) {
                try {
                    File f = new File(path);
                    if (f.exists()) {
                        String content = Files.readString(f.toPath());
                        return new String[] { content };
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
            return new String[] { null };
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "content of file " + filePath.toString(e, debug);
        }
    }

    /**
     * Effect to delete an existing network file.
     */
    public static class EffDeleteFile extends Effect {
        private Expression<String> filePath;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            filePath = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String path = filePath.getSingle(e);
            if (path != null) {
                File file = new File(path);

                if (file.exists()) {
                    boolean deleted = file.delete();
                    if (!deleted) {
                        System.out.println("Failed to delete file: " + path);
                    }
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "delete file " + filePath.toString(e, debug);
        }
    }
}
