package com.example.chess;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.util.function.Consumer;

/**
 * Talks to a Stockfish process using the UCI protocol.
 * Every line Stockfish prints is passed to the listener on a background thread.
 */
public class Engine {
    private final Process process;
    private final PrintWriter input;
    private volatile Consumer<String> listener = line -> { };

    public Engine() throws IOException {
        process = new ProcessBuilder(findStockfish()).redirectErrorStream(true).start();
        input = new PrintWriter(process.getOutputStream(), true);

        Thread reader = new Thread(() -> {
            try (BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = out.readLine()) != null) {
                    listener.accept(line);
                }
            } catch (IOException ignored) {
                // The engine was closed
            }
        }, "stockfish-reader");
        reader.setDaemon(true);
        reader.start();

        send("uci");
    }

    /** Looks for Stockfish: the STOCKFISH_PATH environment variable, then the PATH, then ~/.local/bin. */
    public static String findStockfish() throws IOException {
        String fromEnv = System.getenv("STOCKFISH_PATH");
        if (fromEnv != null && new File(fromEnv).canExecute()) {
            return fromEnv;
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                File candidate = new File(dir, "stockfish");
                if (candidate.canExecute()) {
                    return candidate.getAbsolutePath();
                }
            }
        }
        File local = new File(System.getProperty("user.home"), ".local/bin/stockfish");
        if (local.canExecute()) {
            return local.getAbsolutePath();
        }
        throw new IOException("Stockfish was not found. Install it, or set STOCKFISH_PATH to the stockfish program.");
    }

    public void setListener(Consumer<String> listener) {
        this.listener = listener;
    }

    public void setOption(String name, Object value) {
        send("setoption name " + name + " value " + value);
    }

    public synchronized void send(String command) {
        input.println(command);
    }

    public void close() {
        try {
            send("quit");
        } catch (Exception ignored) {
        }
        process.destroy();
    }
}
