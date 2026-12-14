package de.example.mustanggateway;

import java.nio.file.Path;

/** Ergebnis eines CLI-Aufrufs. outputFile ist null, falls keine Ausgabedatei erzeugt wurde. */
public record CliResult(int exitCode, String stdout, String stderr, Path outputFile) {
}
