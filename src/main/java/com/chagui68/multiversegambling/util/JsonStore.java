package com.chagui68.multiversegambling.util;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * The small JSON files the casino keeps in its data folder: the wallet, the statistics,
 * the seeds and the language choices.
 *
 * <p>Reading is deliberately forgiving. An administrator may edit one of these files by
 * hand until it stops being JSON, and that may never stop the plugin from enabling, so an
 * unreadable file is moved aside as {@code <name>.corrupt} (or {@code .corrupt-<time>}
 * when an older one is already there) and the plugin continues with an empty one; the old
 * copy stays on disk to be inspected.</p>
 *
 * <p>Writing never leaves half a file. The text is rendered on the thread that owns the
 * data (the main thread), written to {@code <name>.tmp} and moved over the old file in one
 * step, so a crash leaves either the old file or the new one. Writes are serialised and
 * stamped when they are rendered: an autosave still running in the background can never
 * overwrite the newer data of the final save on shutdown. A failure is logged and never
 * thrown, so one unwritable file cannot stop the others from being saved.</p>
 */
public final class JsonStore {

    private static final AtomicLong STAMPS = new AtomicLong();
    /** Stamp of the newest text written to each file; guarded by the class lock. */
    private static final Map<Path, Long> WRITTEN = new HashMap<>();

    private JsonStore() {
    }

    /**
     * Reads one file.
     *
     * @param logger where a broken file is reported
     * @return the parsed value, or {@code null} when the file is missing or unusable
     */
    public static <T> T read(Logger logger, File file, Gson gson, Type type) {
        if (!file.isFile()) {
            return null;
        }
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            return gson.fromJson(reader, type);
        } catch (IOException | JsonParseException error) {
            quarantine(logger, file, error);
            return null;
        }
    }

    /**
     * Writes one value right now, on the calling thread.
     */
    public static void write(Logger logger, File file, Gson gson, Type type, Object value) {
        prepare(logger, file, gson.toJson(value, type)).run();
    }

    /**
     * Freezes the text to write and returns the write itself, ready to run on any thread.
     * Call it where the data lives (the main thread) and run the result there or in an
     * asynchronous task.
     */
    public static Runnable prepare(Logger logger, File file, String json) {
        long stamp = STAMPS.incrementAndGet();
        return () -> write(logger, file, json, stamp);
    }

    private static synchronized void write(Logger logger, File file, String json, long stamp) {
        Path target = file.toPath().toAbsolutePath();
        if (WRITTEN.getOrDefault(target, 0L) > stamp) {
            // A newer copy of this file is already on disk.
            return;
        }
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                logger.warning("Could not create the plugin data folder: " + parent.getPath());
            }
            Path temp = target.resolveSibling(file.getName() + ".tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            WRITTEN.put(target, stamp);
        } catch (IOException | RuntimeException error) {
            logger.warning("Could not save " + file.getName() + ": " + error.getMessage());
        }
    }

    /**
     * Moves an unreadable file out of the way so the next save starts from a clean one.
     * An older broken copy is never overwritten.
     */
    private static void quarantine(Logger logger, File file, Throwable error) {
        File broken = file.toPath().resolveSibling(file.getName() + ".corrupt").toFile();
        if (broken.exists()) {
            broken = file.toPath().resolveSibling(file.getName() + ".corrupt-" + System.currentTimeMillis()).toFile();
        }
        boolean moved = !broken.exists() && (file.renameTo(broken) || copied(file, broken));
        logger.warning("Could not read " + file.getName() + " (" + error.getMessage() + "); "
                + (moved ? "the broken file was kept as " + broken.getName()
                        : "the broken file could not be kept and the next save replaces it")
                + " and the plugin continues with an empty one.");
    }

    /** A file locked by another program cannot be renamed, but it can usually be copied. */
    private static boolean copied(File from, File to) {
        try {
            Files.copy(from.toPath(), to.toPath());
            return true;
        } catch (IOException error) {
            return false;
        }
    }
}
