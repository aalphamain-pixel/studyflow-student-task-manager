package com.studyflow.service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * Pure-Java PDF text extractor (no external library available offline).
 *
 * Handles multi-page PDFs whose content streams use FlateDecode (zlib) or
 * plain text, extracting text shown with the Tj / TJ / ' / " operators,
 * literal strings (with escapes) and hex strings. This covers most
 * digitally-created university/school question papers.
 *
 * Honest limits: scanned image PDFs contain no text operators, so they
 * return FAILED_SCANNED_OR_CORRUPT (AI OCR Read via Gemini is a separate manual step).
 * PDFs using custom font encodings without a usable mapping may extract
 * partial/garbled text, reported as PARTIAL.
 */
public final class PdfTextExtractor {

    public record Result(String text, String status, String message, int pageEstimate) {
    }

    public static final String SUCCESS = "SUCCESS";
    public static final String PARTIAL = "PARTIAL";
    public static final String FAILED = "FAILED_SCANNED_OR_CORRUPT";
    public static final String SKIPPED_TOO_LARGE = "SKIPPED_TOO_LARGE";

    /** Above this size extraction is skipped to protect small (512 MB) hosts. */
    public static final int MAX_EXTRACT_BYTES = 6 * 1024 * 1024;
    private static final int MAX_TEXT = 200_000;
    /** Content streams larger than this are almost always images — skip decoding. */
    private static final int MAX_STREAM_BYTES = 1_500_000;
    private static final int MAX_INFLATED_BYTES = 2_000_000;

    private PdfTextExtractor() {
    }

    public static Result extract(byte[] pdf) {
        if (pdf == null || pdf.length < 8) {
            return new Result("", FAILED, "File is empty or too small to be a PDF.", 0);
        }
        if (pdf.length > MAX_EXTRACT_BYTES) {
            return new Result("", SKIPPED_TOO_LARGE,
                    "This PDF is larger than 6 MB, so automatic text extraction was skipped "
                            + "to keep the server stable. The paper is still saved and "
                            + "downloadable. AI OCR Read supports files up to 5 MB, so it "
                            + "cannot read this file either; please view or download the "
                            + "original PDF.", 0);
        }
        String head = new String(pdf, 0, Math.min(pdf.length, 1024), StandardCharsets.ISO_8859_1);
        if (!head.contains("%PDF-")) {
            return new Result("", FAILED,
                    "This file is not a readable PDF (missing PDF header). It may be corrupted.", 0);
        }
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        int pages = countPages(raw);

        StringBuilder out = new StringBuilder();
        int streams = 0;
        int idx = 0;
        while (true) {
            int s = raw.indexOf("stream", idx);
            if (s < 0) break;
            // Skip the "stream" inside "endstream".
            if (s >= 3 && raw.startsWith("end", s - 3)) {
                idx = s + 6;
                continue;
            }
            int dataStart = s + 6;
            if (dataStart < raw.length() && raw.charAt(dataStart) == '\r') dataStart++;
            if (dataStart < raw.length() && raw.charAt(dataStart) == '\n') dataStart++;
            int e = raw.indexOf("endstream", dataStart);
            if (e < 0) break;
            int dataEnd = e;
            while (dataEnd > dataStart && (raw.charAt(dataEnd - 1) == '\n' || raw.charAt(dataEnd - 1) == '\r')) {
                dataEnd--;
            }
            if (dataEnd - dataStart > MAX_STREAM_BYTES) {
                idx = e + 9;
                continue;
            }
            byte[] chunk = new byte[dataEnd - dataStart];
            System.arraycopy(pdf, dataStart, chunk, 0, chunk.length);
            String dict = raw.substring(Math.max(0, s - 600), s);
            String content = decodeStream(chunk, dict.contains("FlateDecode"));
            if (content != null && (content.contains("Tj") || content.contains("TJ")
                    || content.contains("BT"))) {
                streams++;
                extractFromContent(content, out);
                out.append("\n");
                if (out.length() > MAX_TEXT) break;
            }
            idx = e + 9;
        }

        String text = clean(out.toString());
        if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        if (pages == 0) pages = Math.max(streams, text.isEmpty() ? 0 : 1);

        if (text.length() >= 50 && printableRatio(text) > 0.85) {
            return new Result(text, SUCCESS,
                    "Text extracted from " + pages + " page(s).", pages);
        }
        if (text.length() >= 10) {
            return new Result(text, PARTIAL,
                    "Only part of the text could be read (custom fonts or scanned pages). "
                            + "Please check against the original PDF.", pages);
        }
        return new Result(text, FAILED,
                "No readable text found. This looks like a scanned/image PDF or a corrupted file. "
                        + "Use AI OCR Read in the paper reader (Gemini vision, up to 5 attempts "
                        + "per user per day, PDF up to 5 MB). OCR success is reported only when "
                        + "text extraction actually succeeds. The paper itself is still saved "
                        + "and downloadable.", pages);
    }

    private static int countPages(String raw) {
        Matcher m = Pattern.compile("/Type\\s*/Page(?![a-zA-Z])").matcher(raw);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    private static String decodeStream(byte[] chunk, boolean flate) {
        if (flate) {
            try {
                Inflater inf = new Inflater();
                inf.setInput(chunk);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                while (!inf.finished()) {
                    int n = inf.inflate(buf);
                    if (n == 0) {
                        if (inf.needsInput() || inf.needsDictionary()) break;
                    } else {
                        bos.write(buf, 0, n);
                    }
                    if (bos.size() > MAX_INFLATED_BYTES) break;
                }
                inf.end();
                if (bos.size() > 0) return bos.toString(StandardCharsets.ISO_8859_1);
            } catch (Exception ignored) {
                // fall through to raw attempt
            }
        }
        String raw = new String(chunk, StandardCharsets.ISO_8859_1);
        return raw.contains("BT") ? raw : null;
    }

    /** Tokenize a content stream and collect shown text. */
    private static void extractFromContent(String c, StringBuilder out) {
        List<Object> stack = new ArrayList<>();
        int i = 0, len = c.length();
        while (i < len && out.length() <= MAX_TEXT) {
            char ch = c.charAt(i);
            if (ch == '(') {
                StringBuilder sb = new StringBuilder();
                i = parseLiteral(c, i, sb);
                stack.add(sb.toString());
            } else if (ch == '<' && i + 1 < len && c.charAt(i + 1) != '<') {
                int end = c.indexOf('>', i);
                if (end < 0) break;
                stack.add(decodeHex(c.substring(i + 1, end)));
                i = end + 1;
            } else if (ch == '[') {
                List<Object> arr = new ArrayList<>();
                i++;
                while (i < len && c.charAt(i) != ']') {
                    char a = c.charAt(i);
                    if (a == '(') {
                        StringBuilder sb = new StringBuilder();
                        i = parseLiteral(c, i, sb);
                        arr.add(sb.toString());
                    } else if (a == '<' && i + 1 < len && c.charAt(i + 1) != '<') {
                        int end = c.indexOf('>', i);
                        if (end < 0) { i = len; break; }
                        arr.add(decodeHex(c.substring(i + 1, end)));
                        i = end + 1;
                    } else if (Character.isWhitespace(a)) {
                        i++;
                    } else {
                        int j = i;
                        while (j < len && !Character.isWhitespace(c.charAt(j)) && c.charAt(j) != ']') j++;
                        arr.add(c.substring(i, j));
                        i = j;
                    }
                }
                i++; // skip ]
                stack.add(arr);
            } else if (Character.isWhitespace(ch)) {
                i++;
            } else {
                int j = i;
                while (j < len && !Character.isWhitespace(c.charAt(j))
                        && "()<>[]{}/%".indexOf(c.charAt(j)) < 0) j++;
                if (j == i) { // delimiter char like / or %
                    if (ch == '%') {
                        int nl = c.indexOf('\n', i);
                        i = nl < 0 ? len : nl + 1;
                    } else {
                        // name token /Foo — push and move on
                        int k = i + 1;
                        while (k < len && !Character.isWhitespace(c.charAt(k))
                                && "()<>[]{}/%".indexOf(c.charAt(k)) < 0) k++;
                        stack.add(c.substring(i, k));
                        i = k;
                    }
                    continue;
                }
                String word = c.substring(i, j);
                i = j;
                switch (word) {
                    case "Tj", "'", "\"" -> {
                        Object top = stack.isEmpty() ? null : stack.get(stack.size() - 1);
                        if (top instanceof String s) appendText(out, s);
                        if (!word.equals("Tj")) out.append("\n");
                        stack.clear();
                    }
                    case "TJ" -> {
                        Object top = stack.isEmpty() ? null : stack.get(stack.size() - 1);
                        if (top instanceof List<?> arr) {
                            for (Object o : arr) {
                                if (o instanceof String s) out.append(s);
                                else {
                                    try {
                                        if (Double.parseDouble(o.toString()) < -120) out.append(' ');
                                    } catch (NumberFormatException ignored) {
                                    }
                                }
                            }
                            out.append(' ');
                        }
                        stack.clear();
                    }
                    case "Td", "TD", "T*" -> {
                        out.append("\n");
                        stack.clear();
                    }
                    case "ET" -> {
                        out.append("\n");
                        stack.clear();
                    }
                    default -> {
                        // numbers / other operators: keep numbers for TJ spacing, drop rest
                        if (isNumber(word)) stack.add(word);
                        else if (stack.size() > 8) stack.clear();
                    }
                }
            }
        }
    }

    private static void appendText(StringBuilder out, String s) {
        if (s.isEmpty()) return;
        int n = out.length();
        if (n > 0) {
            char last = out.charAt(n - 1);
            if (last != ' ' && last != '\n' && !s.startsWith(" ")) out.append(' ');
        }
        out.append(s);
    }

    /** Parse a literal string starting at '('; returns index after ')'. */
    private static int parseLiteral(String c, int start, StringBuilder sb) {
        int i = start + 1, depth = 1, len = c.length();
        while (i < len && depth > 0) {
            char ch = c.charAt(i++);
            if (ch == '\\' && i < len) {
                char e = c.charAt(i++);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case '(', ')', '\\' -> sb.append(e);
                    case '\n' -> { /* line continuation */ }
                    case '\r' -> { if (i < len && c.charAt(i) == '\n') i++; }
                    default -> {
                        if (e >= '0' && e <= '7') {
                            int val = e - '0';
                            for (int k = 0; k < 2 && i < len; k++) {
                                char d = c.charAt(i);
                                if (d < '0' || d > '7') break;
                                val = val * 8 + (d - '0');
                                i++;
                            }
                            sb.append((char) val);
                        } else {
                            sb.append(e);
                        }
                    }
                }
            } else if (ch == '(') {
                depth++;
                sb.append(ch);
            } else if (ch == ')') {
                depth--;
                if (depth > 0) sb.append(ch);
            } else {
                sb.append(ch);
            }
        }
        return i;
    }

    private static String decodeHex(String hex) {
        String h = hex.replaceAll("\\s+", "");
        if (h.length() % 2 == 1) h += "0";
        byte[] bytes = new byte[h.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            try {
                bytes[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
            } catch (NumberFormatException e) {
                return "";
            }
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static boolean isNumber(String w) {
        try {
            Double.parseDouble(w);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static double printableRatio(String text) {
        if (text.isEmpty()) return 0;
        long ok = text.chars().filter(ch -> ch == '\n' || (ch >= 32 && ch < 0xFFFD
                && !Character.isISOControl(ch))).count();
        return (double) ok / text.length();
    }

    private static String clean(String text) {
        String t = text.replace("\r", "\n")
                .replaceAll("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]", " ")
                .replaceAll("[ \\t]+", " ")
                .replaceAll(" ?\n ?", "\n")
                .replaceAll("\n{3,}", "\n\n");
        return t.trim();
    }

    /**
     * Split extracted text into questions using numbering heuristics
     * (Q1, 1., 1), Question 1...). Falls back to lines ending with '?'.
     */
    public static List<String> splitQuestions(String text) {
        List<String> questions = new ArrayList<>();
        if (text == null || text.isBlank()) return questions;
        Pattern start = Pattern.compile(
                "^\\s*(?:Q(?:uestion)?\\s*\\.?\\s*\\d+\\s*[.)]?|\\d+\\s*[.)])\\s+\\S.*",
                Pattern.CASE_INSENSITIVE);
        StringBuilder current = null;
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (start.matcher(trimmed).matches() && trimmed.length() > 8) {
                if (current != null && current.length() > 15) {
                    questions.add(current.toString().trim());
                }
                current = new StringBuilder(trimmed);
            } else if (current != null && !trimmed.isEmpty()) {
                current.append(' ').append(trimmed);
            }
            if (questions.size() >= 100) break;
        }
        if (current != null && current.length() > 15 && questions.size() < 100) {
            questions.add(current.toString().trim());
        }
        if (questions.isEmpty()) {
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.length() > 20 && trimmed.endsWith("?")) {
                    questions.add(trimmed);
                    if (questions.size() >= 100) break;
                }
            }
        }
        return questions;
    }
}
