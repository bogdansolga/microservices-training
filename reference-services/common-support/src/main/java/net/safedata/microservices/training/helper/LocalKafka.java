package net.safedata.microservices.training.helper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Makes sure a Kafka broker listens on localhost:9092, for the services' context tests: when none does, it runs
 * {@code run-all.sh kafka} (the project's local Kafka in .run/, downloaded and unpacked there the first time).
 * The script waits at most 30 s for the broker; here the start (without a download) is bounded the same way.
 */
public final class LocalKafka {

    private static final int PORT = 9092;
    private static final long MAX_WAIT_SECONDS = 30;
    // a first run downloads the Kafka release (~130 MB) before starting it
    private static final long MAX_DOWNLOAD_SECONDS = 300;

    private LocalKafka() {}

    public static synchronized void ensureRunning() {
        if (listening()) return;

        final Path root = projectRoot();
        final Path script = root.resolve("run-all.sh");
        final boolean downloaded = hasKafkaRelease(root);
        try {
            final Process process = new ProcessBuilder("bash", script.toString(), "kafka")
                    .directory(root.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                    .start();
            final long seconds = downloaded ? MAX_WAIT_SECONDS + 5 : MAX_DOWNLOAD_SECONDS;
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
                process.destroy();
                throw new IllegalStateException("Kafka did not start within " + seconds + " s, see .run/logs/kafka.log");
            }
            if (process.exitValue() != 0 || !listening()) {
                throw new IllegalStateException("Kafka did not start (run-all.sh kafka), see .run/logs/kafka.log");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not run " + script, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while starting Kafka", e);
        }
    }

    private static boolean listening() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", PORT), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // the folder of run-all.sh: the working folder (a module, when Maven runs the tests) or one of its parents
    private static Path projectRoot() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve("run-all.sh"))) return dir;
        }
        throw new IllegalStateException("run-all.sh not found above " + Path.of("").toAbsolutePath());
    }

    private static boolean hasKafkaRelease(final Path root) {
        try (var entries = Files.list(root.resolve(".run"))) {
            return entries.anyMatch(path -> path.getFileName().toString().startsWith("kafka_"));
        } catch (IOException e) {
            return false;
        }
    }
}
