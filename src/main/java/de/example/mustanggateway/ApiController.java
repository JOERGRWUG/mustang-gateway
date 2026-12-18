package de.example.mustanggateway;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api")
public class ApiController {

    private static final Set<String> FORMATS = Set.of("zf", "fx");
    private static final Set<String> VERSIONS = Set.of("1", "2");
    /** Profil-Namen wie vom CLI akzeptiert (v1: BASIC, COMFORT, EXTENDED; v2: siehe Mustang-Doku). */
    private static final java.util.regex.Pattern PROFILE = java.util.regex.Pattern.compile("[A-Za-z0-9 _-]{1,30}");

    private final MustangService mustang;

    public ApiController(MustangService mustang) {
        this.mustang = mustang;
    }

    // ---------------------------------------------------------------- Konvertieren

    @Operation(summary = "PDF/A-1 + XML zu ZUGFeRD/Factur-X-PDF kombinieren (--action combine)")
    @PostMapping(value = "/convert", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> convert(@RequestParam("pdf") MultipartFile pdf,
                                     @RequestParam("xml") MultipartFile xml,
                                     @RequestParam(defaultValue = "zf") String format,
                                     @RequestParam(defaultValue = "2") String version,
                                     @RequestParam(required = false) String profile) throws Exception {
        requirePdf(pdf);
        requireXml(xml);
        if (!FORMATS.contains(format)) throw new BadRequest("format muss 'zf' oder 'fx' sein");
        if (!VERSIONS.contains(version)) throw new BadRequest("version muss '1' oder '2' sein");
        List<String> args = new ArrayList<>(List.of(
                "--source", "in.pdf", "--source-xml", "in.xml", "--out", "out.pdf",
                "--format", format, "--version", version, "--no-additional-attachments"));
        if (profile != null && !profile.isBlank()) {
            if (!PROFILE.matcher(profile).matches()) throw new BadRequest("ungueltiges Profil");
            args.add("--profile");
            args.add(profile);
        }
        return file("combine", List.of(in("in.pdf", pdf), in("in.xml", xml)), args, "out.pdf",
                MediaType.APPLICATION_PDF, "zugferd-" + baseName(pdf, "invoice") + ".pdf");
    }

    @Operation(summary = "PDF/A-1 nach PDF/A-3 ohne ZUGFeRD-Daten (--action a3only)")
    @PostMapping(value = "/a3only", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> a3only(@RequestParam("pdf") MultipartFile pdf) throws Exception {
        requirePdf(pdf);
        return file("a3only", List.of(in("in.pdf", pdf)),
                List.of("--source", "in.pdf", "--out", "out.pdf"), "out.pdf",
                MediaType.APPLICATION_PDF, "a3-" + baseName(pdf, "invoice") + ".pdf");
    }

    @Operation(summary = "PDF/A aus XML erzeugen, ohne ZUGFeRD-Daten (--action pdf)")
    @PostMapping(value = "/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> pdfFromXml(@RequestParam("xml") MultipartFile xml) throws Exception {
        requireXml(xml);
        return file("pdf", List.of(in("in.xml", xml)),
                List.of("--source-xml", "in.xml", "--out", "out.pdf"), "out.pdf",
                MediaType.APPLICATION_PDF, baseName(xml, "invoice") + ".pdf");
    }

    // ---------------------------------------------------------------- Extrahieren / Konvertieren

    @Operation(summary = "XML aus ZUGFeRD-PDF extrahieren (--action extract)")
    @PostMapping(value = "/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> extract(@RequestParam("pdf") MultipartFile pdf) throws Exception {
        requirePdf(pdf);
        return file("extract", List.of(in("in.pdf", pdf)),
                List.of("--source", "in.pdf", "--out", "out.xml"), "out.xml",
                MediaType.APPLICATION_XML, baseName(pdf, "invoice") + ".xml");
    }

    @Operation(summary = "CII-XML nach UBL konvertieren (--action ubl)")
    @PostMapping(value = "/ubl", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> ubl(@RequestParam("xml") MultipartFile xml) throws Exception {
        requireXml(xml);
        return file("ubl", List.of(in("in.xml", xml)),
                List.of("--source", "in.xml", "--out", "out.xml"), "out.xml",
                MediaType.APPLICATION_XML, "ubl-" + baseName(xml, "invoice") + ".xml");
    }

    @Operation(summary = "XML als HTML visualisieren (--action visualize, experimentell)")
    @PostMapping(value = "/visualize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> visualize(@RequestParam("xml") MultipartFile xml) throws Exception {
        requireXml(xml);
        return file("visualize", List.of(in("in.xml", xml)),
                List.of("--source", "in.xml", "--out", "out.html"), "out.html",
                MediaType.TEXT_HTML, baseName(xml, "invoice") + ".html");
    }

    // ---------------------------------------------------------------- Validieren

    @Operation(summary = "ZUGFeRD-PDF, Factur-X oder XRechnung-XML validieren (--action validate)",
            description = "errorsOnly=true liefert nur Fehler (und Warnungen) als Liste statt des kompletten Reports.")
    @PostMapping(value = "/validate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> validate(@RequestParam("file") MultipartFile file,
                                      @RequestParam(defaultValue = "true") boolean noNotices,
                                      @RequestParam(defaultValue = "false") boolean errorsOnly,
                                      @RequestParam(defaultValue = "true") boolean warnings) throws Exception {
        boolean isPdf = looksLikePdf(file);
        if (!isPdf && !looksLikeXml(file)) throw new BadRequest("Datei ist weder PDF noch XML");
        String name = isPdf ? "in.pdf" : "in.xml";
        List<String> args = new ArrayList<>();
        if (noNotices) args.add("--no-notices");
        args.add("--source");
        args.add(name);
        return mustang.run("validate", List.of(in(name, file)), args, null, r -> {
            boolean valid = isValidReport(r.exitCode(), r.stdout());
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("valid", valid);
            body.put("exitCode", r.exitCode());
            if (errorsOnly) {
                List<Map<String, String>> findings = ReportParser.findings(r.stdout(), warnings);
                if (findings != null) {
                    body.put("errorCount", findings.stream().filter(m -> "error".equals(m.get("severity"))).count());
                    body.put("warningCount", findings.stream().filter(m -> "warning".equals(m.get("severity"))).count());
                    body.put("errors", findings);
                    return ResponseEntity.ok(body);
                }
                // Report nicht lesbar: lieber alles liefern als nichts
                body.put("note", "Report nicht als XML lesbar, Rohausgabe wird geliefert");
            }
            body.put("report", r.stdout());
            body.put("stderr", r.stderr());
            return ResponseEntity.ok(body);
        });
    }

    // ---------------------------------------------------------------- Hilfsmethoden

    private static final java.util.regex.Pattern STATUS_INVALID =
            java.util.regex.Pattern.compile("status\\s*=\\s*[\"']invalid[\"']");
    private static final java.util.regex.Pattern SUMMARY_VALID =
            java.util.regex.Pattern.compile("<summary\\s+status\\s*=\\s*[\"']valid[\"']");

    /** Gueltig nur bei Exit-Code 0, mindestens einer gueltigen Zusammenfassung und KEINEM ungueltigen Status. */
    static boolean isValidReport(int exitCode, String report) {
        return exitCode == 0
                && SUMMARY_VALID.matcher(report).find()
                && !STATUS_INVALID.matcher(report).find();
    }

    private ResponseEntity<?> file(String action, List<MustangService.Input> inputs, List<String> args,
                                   String outName, MediaType type, String downloadName) throws Exception {
        return mustang.run(action, inputs, args, outName, r -> {
            if (r.exitCode() != 0 || r.outputFile() == null) {
                return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of(
                        "error", "Mustang-CLI meldete einen Fehler",
                        "exitCode", r.exitCode(),
                        "stdout", r.stdout(),
                        "stderr", r.stderr()));
            }
            try {
                byte[] bytes = Files.readAllBytes(r.outputFile());
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(downloadName).build().toString())
                        .contentType(type)
                        .body(bytes);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static MustangService.Input in(String name, MultipartFile f) throws IOException {
        return new MustangService.Input(name, f.getBytes());
    }

    private static String baseName(MultipartFile f, String fallback) {
        String n = f.getOriginalFilename();
        if (n == null || n.isBlank()) return fallback;
        n = n.replaceAll(".*[\\\\/]", "").replaceAll("\\.[^.]*$", "").replaceAll("[^A-Za-z0-9._-]", "_");
        return n.isBlank() ? fallback : n;
    }

    private static void requirePdf(MultipartFile f) throws IOException {
        if (!looksLikePdf(f)) throw new BadRequest("Datei ist kein PDF");
    }

    private static void requireXml(MultipartFile f) throws IOException {
        if (!looksLikeXml(f)) throw new BadRequest("Datei ist kein XML");
    }

    private static boolean looksLikePdf(MultipartFile f) throws IOException {
        byte[] b = f.getBytes();
        return b.length > 8 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F';
    }

    private static boolean looksLikeXml(MultipartFile f) throws IOException {
        byte[] b = f.getBytes();
        int i = (b.length > 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) ? 3 : 0;
        while (i < b.length && Character.isWhitespace(b[i])) i++;
        return i < b.length && b[i] == '<';
    }

    // ---------------------------------------------------------------- Fehlerbehandlung

    static class BadRequest extends RuntimeException {
        BadRequest(String m) {
            super(m);
        }
    }

    @ExceptionHandler(BadRequest.class)
    public ResponseEntity<Map<String, String>> badRequest(BadRequest e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(MustangService.CliTimeoutException.class)
    public ResponseEntity<Map<String, String>> timeout(MustangService.CliTimeoutException e) {
        return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> unavailable(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
