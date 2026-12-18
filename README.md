# Mustang Gateway

REST-API und Web-Oberfläche um das [Mustang-CLI](https://www.mustangproject.org/kommandozeile/?lang=de)
(ZUGFeRD / Factur-X / XRechnung): Validieren, PDF+XML kombinieren, XML extrahieren, CII→UBL u. a.
Spring Boot 3 / Java 17, das CLI-JAR wird pro Aufruf als Prozess gestartet.

## Start

    # lokal (Port 8080, API-Key optional):
    docker compose -f docker-compose.local.yml up --build
    # Produktion hinter Traefik (MUSTANG_API_KEY und DOMAIN erforderlich):
    MUSTANG_API_KEY=geheim DOMAIN=rechnung.example.de docker compose up -d --build

Das Mustang-CLI 2.27.0 wird beim Build geladen.

- Web-UI:   http://localhost:8080/
- API-Doku: http://localhost:8080/swagger-ui.html
- Health:   http://localhost:8080/actuator/health

Ohne Docker: `mvn package`, JAR von mustangproject.org laden, dann
`MUSTANG_JAR=/pfad/Mustang-CLI-2.27.0.jar java -jar target/mustang-gateway-1.0.0.jar`.

## Endpunkte (multipart/form-data, ggf. Header `X-API-Key`)

| Endpoint | Felder | Antwort |
|---|---|---|
| POST /api/validate | `file` (PDF/XML), `noNotices`, `errorsOnly`, `warnings` | JSON `{valid, exitCode, report, stderr}`; mit `errorsOnly=true`: `{valid, exitCode, errorCount, warningCount, errors[]}` |
| POST /api/convert | `pdf`, `xml`, `format` (zf/fx), `version` (1/2), `profile` | ZUGFeRD-PDF |
| POST /api/extract | `pdf` | XML |
| POST /api/ubl | `xml` | UBL-XML |
| POST /api/visualize | `xml` | HTML |
| POST /api/a3only | `pdf` | PDF/A-3 |
| POST /api/pdf | `xml` | PDF/A |

    curl -F file=@rechnung.pdf http://localhost:8080/api/validate
    curl -F file=@rechnung.pdf -F errorsOnly=true http://localhost:8080/api/validate
    curl -F pdf=@rechnung.pdf -F xml=@factur-x.xml -F profile=EN16931 -o out.pdf http://localhost:8080/api/convert

## Hinweise
- Mustang erzeugt **kein** XML aus einem reinen PDF: für `convert` braucht man Rechnungs-XML (z. B. aus dem ERP).
- Quell-PDF für `combine` muss PDF/A-1 sein.
- Konfiguration über Umgebungsvariablen: `MUSTANG_JAR`, `MUSTANG_XMX`, `MUSTANG_TIMEOUT`, `MUSTANG_MAX_CONCURRENT`, `MUSTANG_API_KEY`.
- Dateien werden nur in einem Temp-Verzeichnis pro Aufruf gehalten und danach gelöscht.
- `valid` ist nur `true` bei Exit-Code 0, einer gültigen Zusammenfassung und ohne ungültigen Status im Report. Timeouts liefern HTTP 504.
- Swagger-UI und API-Doku sind nicht durch den API-Key geschützt (nur `/api/**`).
- Hinter einem Reverse-Proxy mit TLS betreiben; Rechnungen enthalten personenbezogene Daten.
