package com.bubie.fabric;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A small config file: Fabric has none of its own, and Bubie takes no required dependency for it. It reads and writes
 * the same flat TOML as the NeoForge branch ({@code key = value}, comments with #), so a file can be copied over.
 */
public final class ModConfigSpec {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<String, Value<?>> values;
    private volatile boolean loaded;
    /** This computer's own values, while a server's are in force. */
    private Map<String, String> own;

    private ModConfigSpec(Map<String, Value<?>> values) {
        this.values = values;
    }

    public boolean isLoaded() {
        return loaded;
    }

    /** Reads the file; a missing or incomplete one is written again, with what it had and the defaults for the rest. */
    public synchronized void load(Path file) {
        Map<String, String> read = new LinkedHashMap<>();
        boolean complete = false;
        if (Files.exists(file)) {
            try {
                for (String raw : Files.readAllLines(file)) {
                    String line = raw.strip();
                    int eq = line.indexOf('=');
                    if (line.startsWith("#") || eq < 1) continue;
                    String value = line.substring(eq + 1).strip();
                    int comment = value.indexOf('#');
                    if (comment >= 0) value = value.substring(0, comment).strip();
                    read.put(unquote(line.substring(0, eq).strip()), value);
                }
            } catch (IOException e) {
                // not written over: what is in there may still be good
                LOGGER.error("Bubie could not read {}, using the defaults", file, e);
                reset();
                loaded = true;
                return;
            }
            complete = read.keySet().containsAll(values.keySet());
        }
        reset();
        for (Map.Entry<String, Value<?>> entry : values.entrySet()) {
            String text = read.get(entry.getKey());
            if (text != null && !entry.getValue().parse(text)) {
                LOGGER.warn("Bubie config {}: {} = {} is not valid, using {}", file.getFileName(), entry.getKey(), text,
                        entry.getValue().get());
                complete = false;
            }
        }
        loaded = true;
        if (!complete) save(file);
    }

    private static String unquote(String key) {
        return key.length() > 1 && key.startsWith("\"") && key.endsWith("\"") ? key.substring(1, key.length() - 1) : key;
    }

    private void reset() {
        values.values().forEach(Value::reset);
    }

    private void save(Path file) {
        StringBuilder out = new StringBuilder();
        values.forEach((key, value) -> {
            for (String line : value.comment) out.append('#').append(line).append('\n');
            out.append("#Default: ").append(value.fallback).append('\n');
            if (value.range() != null) out.append("#Range: ").append(value.range()).append('\n');
            out.append(key).append(" = ").append(value.get()).append("\n\n");
        });
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, out.toString());
        } catch (IOException e) {
            LOGGER.error("Bubie could not write {}", file, e);
        }
    }

    /** Every value as text, to send to a player who joins. */
    public synchronized Map<String, String> export() {
        Map<String, String> out = new LinkedHashMap<>();
        values.forEach((key, value) -> out.put(key, String.valueOf(value.get())));
        return out;
    }

    /** On a client: the server's values are the ones in force until {@link #restoreOwn()}. */
    public synchronized void useRemote(Map<String, String> remote) {
        if (own == null) own = export();
        apply(remote);
    }

    public synchronized void restoreOwn() {
        if (own == null) return;
        apply(own);
        own = null;
    }

    private void apply(Map<String, String> from) {
        from.forEach((key, text) -> {
            Value<?> value = values.get(key);
            if (value != null) value.parse(text);
        });
    }

    public abstract static class Value<T> implements Supplier<T> {
        private final T fallback;
        private final List<String> comment;
        private volatile T value;

        private Value(T fallback, List<String> comment) {
            this.fallback = fallback;
            this.comment = comment;
            this.value = fallback;
        }

        @Override
        public T get() {
            return value;
        }

        public T getDefault() {
            return fallback;
        }

        /** Changes the value in memory (the file keeps what it says). */
        public void set(T value) {
            this.value = value;
        }

        private void reset() {
            value = fallback;
        }

        /** Takes the value written in the file; false when it is not one. */
        abstract boolean parse(String text);

        String range() {
            return null;
        }
    }

    public static final class BooleanValue extends Value<Boolean> {
        private BooleanValue(boolean fallback, List<String> comment) {
            super(fallback, comment);
        }

        @Override
        boolean parse(String text) {
            if (!text.equals("true") && !text.equals("false")) return false;
            set(text.equals("true"));
            return true;
        }
    }

    public static final class IntValue extends Value<Integer> {
        private final int min, max;

        private IntValue(int fallback, int min, int max, List<String> comment) {
            super(fallback, comment);
            this.min = min;
            this.max = max;
        }

        @Override
        boolean parse(String text) {
            try {
                long n = Long.parseLong(text.replace("_", ""));
                set((int) Math.max(min, Math.min(max, n)));
                return n >= min && n <= max;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        @Override
        String range() {
            return min + " ~ " + max;
        }
    }

    public static final class DoubleValue extends Value<Double> {
        private final double min, max;

        private DoubleValue(double fallback, double min, double max, List<String> comment) {
            super(fallback, comment);
            this.min = min;
            this.max = max;
        }

        @Override
        boolean parse(String text) {
            try {
                double n = Double.parseDouble(text.replace("_", ""));
                if (Double.isNaN(n)) return false;
                set(Math.max(min, Math.min(max, n)));
                return n >= min && n <= max;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        @Override
        String range() {
            return min + " ~ " + max;
        }
    }

    public static final class Builder {
        private final Map<String, Value<?>> values = new LinkedHashMap<>();
        private List<String> comment = List.of();

        public Builder comment(String... lines) {
            comment = new ArrayList<>(List.of(lines));
            return this;
        }

        public BooleanValue define(String key, boolean fallback) {
            return add(key, new BooleanValue(fallback, comment));
        }

        public IntValue defineInRange(String key, int fallback, int min, int max) {
            return add(key, new IntValue(fallback, min, max, comment));
        }

        public DoubleValue defineInRange(String key, double fallback, double min, double max) {
            return add(key, new DoubleValue(fallback, min, max, comment));
        }

        private <V extends Value<?>> V add(String key, V value) {
            values.put(key, value);
            comment = List.of();
            return value;
        }

        public ModConfigSpec build() {
            return new ModConfigSpec(new LinkedHashMap<>(values));
        }
    }
}
