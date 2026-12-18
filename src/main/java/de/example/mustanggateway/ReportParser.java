package de.example.mustanggateway;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Zieht Fehler und Warnungen aus dem XML-Report des Mustang-CLI (ohne Info-/Notice-Ballast). */
final class ReportParser {

    private ReportParser() {
    }

    /** Liefert die Meldungen oder null, falls der Report nicht als XML lesbar ist. */
    static List<Map<String, String>> findings(String stdout, boolean includeWarnings) {
        if (stdout == null) return null;
        int start = stdout.indexOf("<validation");
        int end = stdout.lastIndexOf("</validation>");
        if (start < 0 || end < start) return null;
        String xml = stdout.substring(start, end + "</validation>".length());
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            Element root = f.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
            List<Map<String, String>> out = new ArrayList<>();
            collect(root, "", includeWarnings, out);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static void collect(Element e, String part, boolean warnings, List<Map<String, String>> out) {
        String name = e.getTagName();
        if (name.equals("pdf") || name.equals("xml")) part = name;
        if (name.equals("error") || (warnings && name.equals("warning"))) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("severity", name);
            if (!part.isEmpty()) m.put("part", part);
            for (String a : new String[]{"type", "criterion", "location"}) {
                if (e.hasAttribute(a) && !e.getAttribute(a).isBlank()) m.put(a, e.getAttribute(a));
            }
            m.put("message", e.getTextContent().trim());
            out.add(m);
            return;
        }
        NodeList kids = e.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node n = kids.item(i);
            if (n instanceof Element c) collect(c, part, warnings, out);
        }
    }
}
