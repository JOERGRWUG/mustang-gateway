package de.example.mustanggateway;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Startet das Mustang-CLI als Prozess. Pro Aufruf wird ein eigenes Temp-Verzeichnis verwendet;
 * Dateinamen sind fest vorgegeben (keine Nutzereingaben im Dateisystem), Argumente werden als
 * Liste uebergeben (keine Shell, keine Injection).
 */
@Service
public class MustangService {

    private final MustangProperties props;
    private final Semaphore slots;

    public MustangService(MustangProperties props) {
        this.props = props;
        this.slots = new Semaphore(Math.max(1, props.maxConcurrent()));
    }

    /** Mustang-CLI hat das Zeitlimit ueberschritten. */
    public static class CliTimeoutException extends RuntimeException {
        public CliTimeoutException(String m) {
            super(m);
        }
    }

    /** Eingabedatei fuer einen Aufruf: Name im Arbeitsverzeichnis + Inhalt. */
    public record Input(String name, byte[] data) {
    }

    /**
     * @param action     Mustang-Aktion (combine, validate, ...)
     * @param inputs     Dateien, die ins Arbeitsverzeichnis geschrieben werden
     * @param args       zusaetzliche Argumente (Dateinamen relativ zum Arbeitsverzeichnis)
     * @param outputName Name der erwarteten Ausgabedatei oder null
     * @param consumer   verarbeitet das Ergebnis, solange das Temp-Verzeichnis noch existiert
     */
    public <T> T run(String action, List<Input> inputs, List<String> args, String outputName,
                     java.util.function.Function<CliResult, T> consumer) throws IOException, InterruptedException {
        if (!slots.tryAcquire(30, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Server ausgelastet, bitte spaeter erneut versuchen");
        }
        Path dir = Files.createTempDirectory("mustang-");
        try {
            for (Input in : inputs) {
                Files.write(dir.resolve(in.name()), in.data());
            }
            List<String> cmd = new ArrayList<>();
            cmd.add(props.javaCmd());
            cmd.add("-Xmx" + props.xmx());
            cmd.add("-Dfile.encoding=UTF-8");
            cmd.add("-jar");
            cmd.add(props.jarPath());
            cmd.add("--action");
            cmd.add(action);
            cmd.addAll(args);

            Path outFile = dir.resolve("stdout.txt");
            Path errFile = dir.resolve("stderr.txt");
            Process p = new ProcessBuilder(cmd)
                    .directory(dir.toFile())
                    .redirectOutput(outFile.toFile())
                    .redirectError(errFile.toFile())
                    .redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null")))
                    .start();
            if (!p.waitFor(props.timeoutSeconds(), TimeUnit.SECONDS)) {
                p.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
                throw new CliTimeoutException("Mustang-CLI Timeout nach " + props.timeoutSeconds() + "s");
            }
            String stdout = Files.readString(outFile, StandardCharsets.UTF_8);
            String stderr = Files.readString(errFile, StandardCharsets.UTF_8);
            Path result = null;
            if (outputName != null && Files.isRegularFile(dir.resolve(outputName))) {
                result = dir.resolve(outputName);
            }
            return consumer.apply(new CliResult(p.exitValue(), stdout, stderr, result));
        } finally {
            slots.release();
            deleteRecursively(dir);
        }
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(pa -> pa.toFile().delete());
        } catch (IOException ignored) {
            // Aufraeumen ist Best Effort
        }
    }
}
