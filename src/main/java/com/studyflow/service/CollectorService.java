package com.studyflow.service;

import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.QuestionPaper;
import com.studyflow.model.StagedPaper;
import com.studyflow.model.Student;
import com.studyflow.repository.QuestionPaperRepository;
import com.studyflow.repository.StagedPaperRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Automatic Paper Collector (admin only).
 *
 * Flow: discover official candidates -> stage download into staged_papers ->
 * verify content vs metadata -> admin approves -> atomic import into
 * question_papers. Nothing enters the public Question Bank without explicit
 * admin approval; existing records are never modified or deleted here.
 *
 * Source connectors are modular: CBSE parses its official index page;
 * TN DGE / Anna University / CISCE connectors probe the official site and
 * record inaccessibility honestly instead of inventing paper URLs.
 */
@Service
public class CollectorService {

    private static final Logger log = LoggerFactory.getLogger(CollectorService.class);
    static final long MAX_STAGE_BYTES = 10L * 1024 * 1024;
    /** ZIP bundles can be large; we stream and keep only one PDF entry. */
    static final long MAX_ZIP_STREAM_BYTES = 90L * 1024 * 1024;
    private static final Set<String> OFFICIAL_DOMAINS = Set.of(
            "cbse.gov.in", "www.cbse.gov.in", "dge.tn.gov.in",
            "annauniv.edu", "www.annauniv.edu", "cisce.org", "www.cisce.org");
    private static final String CBSE_INDEX = "https://www.cbse.gov.in/cbsenew/question-paper.html";

    /**
     * Explicit subject mapping. ORDER MATTERS: SOCIAL_SCIENCE is checked
     * before SCIENCE — the old import script matched the substring "science"
     * inside "Social_Science" and swapped the two files (see
     * docs/SCIENCE_SOCIAL_MAPPING.md). Never classify by loose substring.
     */
    record SubjectRule(String token, String subject, String codeX, String codeXII) {}
    static final List<SubjectRule> CBSE_SUBJECTS = List.of(
            new SubjectRule("SOCIAL_SCIENCE", "Social Science", "087", null),
            new SubjectRule("SOCIALSCIENCE", "Social Science", "087", null),
            new SubjectRule("MATHEMATICS_STANDARD", "Mathematics", "041", "041"),
            new SubjectRule("MATHEMATICS", "Mathematics", "041", "041"),
            new SubjectRule("APPLIED_MATH", "Applied Mathematics", null, "241"),
            new SubjectRule("COMPUTER_SCIENCE", "Computer Science", null, "091"),
            new SubjectRule("ENGLISH_LANGUAGE_AND_LITERATURE", "English", "184", null),
            new SubjectRule("ENGLISH_CORE", "English", null, "001"),
            new SubjectRule("ENGLISH", "English", "184", "001"),
            new SubjectRule("PHYSICS", "Physics", null, "042"),
            new SubjectRule("CHEMISTRY", "Chemistry", null, "043"),
            new SubjectRule("BIOLOGY", "Biology", null, "044"),
            new SubjectRule("DATA_SCIENCE", "Data Science", "419", "843"),
            new SubjectRule("ARTIFICIAL_INTELLIGENCE", "Artificial Intelligence", "417", "844"),
            new SubjectRule("SCIENCE", "Science", "086", null),
            new SubjectRule("ACCOUNTANCY", "Accountancy", null, "055"),
            new SubjectRule("BUSINESS_STUDIES", "Business Studies", null, "054"),
            new SubjectRule("ECONOMICS", "Economics", null, "030"),
            new SubjectRule("HISTORY", "History", null, "027"),
            new SubjectRule("GEOGRAPHY", "Geography", null, "029"),
            new SubjectRule("POLITICAL_SCIENCE", "Political Science", null, "028"),
            new SubjectRule("TAMIL", "Tamil", "006", "006"),
            new SubjectRule("HINDI", "Hindi", "002", "002")
    );

    /** Content keywords used to verify a PDF really is the claimed subject. */
    static final Map<String, List<String>> SUBJECT_KEYWORDS = Map.ofEntries(
            Map.entry("Science", List.of("science", "physics", "chemistry", "biology", "electric", "acid")),
            Map.entry("Social Science", List.of("social science", "history", "geography", "civics", "economics", "democracy")),
            Map.entry("Mathematics", List.of("mathematics", "triangle", "algebra", "geometry", "probability")),
            Map.entry("Physics", List.of("physics", "optics", "current", "magnet")),
            Map.entry("Chemistry", List.of("chemistry", "reaction", "mole", "organic")),
            Map.entry("Biology", List.of("biology", "cell", "genetics", "organism")),
            Map.entry("English", List.of("english", "passage", "grammar", "comprehension")),
            Map.entry("Computer Science", List.of("computer science", "python", "database", "programming"))
    );

    private final StagedPaperRepository staged;
    private final QuestionPaperRepository papers;
    private final AuthService auth;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public CollectorService(StagedPaperRepository staged, QuestionPaperRepository papers, AuthService auth) {
        this.staged = staged;
        this.papers = papers;
        this.auth = auth;
    }

    private Student requireAdmin(Long userId) {
        Student user = auth.requireStudent(userId);
        if (user.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only the admin can use the Automatic Paper Collector.");
        }
        return user;
    }

    /* ---------------- Discovery (connectors) ---------------- */

    public record SourceProbe(String board, String officialUrl, boolean accessible,
                              String detail, int discovered) {}

    /** Probe all four official sources; CBSE also discovers candidates. */
    @Transactional
    public List<SourceProbe> discover(Long adminId, String boardFilter) {
        requireAdmin(adminId);
        List<SourceProbe> out = new ArrayList<>();
        if (boardFilter == null || boardFilter.isBlank() || boardFilter.equalsIgnoreCase("CBSE")) {
            out.add(discoverCbse());
        }
        if (boardFilter == null || boardFilter.isBlank() || boardFilter.equalsIgnoreCase("TN")) {
            out.add(probe("TN State Board", "https://dge.tn.gov.in/",
                    "Official DGE site; no public question-paper index was reachable from this server."));
        }
        if (boardFilter == null || boardFilter.isBlank() || boardFilter.equalsIgnoreCase("ANNA")) {
            out.add(probe("Anna University", "https://www.annauniv.edu/",
                    "Official site reachable, but no public semester question-paper repository found; papers are not invented."));
        }
        if (boardFilter == null || boardFilter.isBlank() || boardFilter.equalsIgnoreCase("ICSE")) {
            out.add(probe("ICSE/ISC", "https://cisce.org/",
                    "Official CISCE site; specimen papers are never labelled as previous-year papers."));
        }
        return out;
    }

    private SourceProbe probe(String board, String url, String note) {
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(25))
                    .header("User-Agent", "StudyFlowCollector/1.0").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            boolean ok = r.statusCode() >= 200 && r.statusCode() < 400;
            return new SourceProbe(board, url, ok,
                    "HTTP " + r.statusCode() + ". " + note, 0);
        } catch (Exception e) {
            log.warn("Collector probe failed for {}: {}", board, e.getClass().getSimpleName());
            return new SourceProbe(board, url, false,
                    "Unreachable from this server (" + e.getClass().getSimpleName() + "). " + note, 0);
        }
    }

    private SourceProbe discoverCbse() {
        String html;
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(CBSE_INDEX))
                    .timeout(Duration.ofSeconds(40))
                    .header("User-Agent", "StudyFlowCollector/1.0").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                return new SourceProbe("CBSE", CBSE_INDEX, false, "HTTP " + r.statusCode(), 0);
            }
            html = r.body();
        } catch (Exception e) {
            return new SourceProbe("CBSE", CBSE_INDEX, false,
                    "Unreachable (" + e.getClass().getSimpleName() + ")", 0);
        }
        int added = 0;
        Matcher m = Pattern.compile("href=\"(question-paper/[^\"]+\\.(?:zip|pdf))\"", Pattern.CASE_INSENSITIVE)
                .matcher(html);
        Set<String> seen = new HashSet<>();
        while (m.find()) {
            String rel = m.group(1);
            String url = "https://www.cbse.gov.in/cbsenew/" + rel;
            if (!seen.add(url) || staged.findFirstBySourceUrl(url).isPresent()) continue;
            StagedPaper s = classifyCbsePath(rel, url);
            if (s == null) continue; // unmapped subject: skip rather than guess
            staged.save(s);
            added++;
        }
        return new SourceProbe("CBSE", CBSE_INDEX, true,
                "Official index parsed; new candidates staged as DISCOVERED (not downloaded).", added);
    }

    /** Parse e.g. question-paper/2025/X/087_Social_Science.zip explicitly. */
    public static StagedPaper classifyCbsePath(String rel, String url) {
        String upper = rel.toUpperCase(Locale.ROOT);
        Integer year = null;
        Matcher ym = Pattern.compile("(20\\d\\d)").matcher(rel);
        if (ym.find()) year = Integer.parseInt(ym.group(1));
        Integer classLevel = upper.contains("/XII/") || upper.contains("-XII") ? 12
                : upper.contains("/X/") ? 10 : null;
        if (year == null || classLevel == null) return null;
        String file = rel.substring(rel.lastIndexOf('/') + 1)
                .replaceAll("(?i)\\.(zip|pdf)$", "")
                .replaceAll("^\\d+[_-]", "")
                .toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        for (SubjectRule rule : CBSE_SUBJECTS) {
            if (file.equals(rule.token()) || file.startsWith(rule.token() + "_")
                    || file.contains("_" + rule.token())) {
                StagedPaper s = new StagedPaper();
                s.setBoard("CBSE");
                s.setInstitution("CBSE");
                s.setClassLevel(classLevel);
                s.setSubject(rule.subject());
                s.setSubjectCode(classLevel == 10 ? rule.codeX() : rule.codeXII());
                s.setYear(year);
                s.setExamType(upper.contains("COMPTT") || upper.contains("COMPARTMENT") ? "OTHER" : "ANNUAL");
                s.setTitle("CBSE Class " + classLevel + " " + rule.subject() + " " + year);
                s.setSourceUrl(url);
                s.setSourceDomain("www.cbse.gov.in");
                s.setOriginalFileName(rel.substring(rel.lastIndexOf('/') + 1));
                s.setStatus(StagedPaper.Status.DISCOVERED);
                s.setVerificationNotes("Discovered on official CBSE index; not yet downloaded or verified.");
                return s;
            }
        }
        return null;
    }

    /* ---------------- Staging download + verification ---------------- */

    @Transactional
    public StagedPaper stageDownload(Long adminId, Long stagedId) {
        requireAdmin(adminId);
        StagedPaper s = staged.findById(stagedId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Staged paper not found."));
        if (s.getStatus() == StagedPaper.Status.APPROVED_IMPORTED) {
            throw new ApiExceptions.Conflict("Already imported; staging again is not allowed.");
        }
        s.setRetryCount(s.getRetryCount() + 1);
        try {
            byte[] pdf = downloadOfficialPdf(s.getSourceUrl());
            return finishStaging(s, pdf);
        } catch (ApiExceptions.BadRequest e) {
            s.setStatus(StagedPaper.Status.FAILED);
            s.setErrorMessage(e.getMessage());
            return staged.save(s);
        } catch (Exception e) {
            s.setStatus(StagedPaper.Status.FAILED);
            s.setErrorMessage("Download failed (" + e.getClass().getSimpleName() + "). Retry is safe.");
            return staged.save(s);
        }
    }

    /** Manual staging (admin uploads a file into staging for review/testing). */
    @Transactional
    public StagedPaper stageManual(Long adminId, byte[] bytes, String fileName, String board,
                                   String subject, String subjectCode, Integer classLevel,
                                   Integer year, String sourceUrl) {
        requireAdmin(adminId);
        if (bytes == null || bytes.length == 0) throw new ApiExceptions.BadRequest("Empty file.");
        if (bytes.length > MAX_STAGE_BYTES) {
            throw new ApiExceptions.BadRequest("File is over the 10 MB staging limit; nothing was stored.");
        }
        StagedPaper s = new StagedPaper();
        s.setBoard(board == null || board.isBlank() ? "CBSE" : board.trim());
        s.setInstitution(s.getBoard());
        s.setSubject(subject);
        s.setSubjectCode(subjectCode);
        s.setClassLevel(classLevel);
        s.setYear(year);
        s.setTitle(s.getBoard() + " Class " + classLevel + " " + subject + " " + year);
        s.setSourceUrl(sourceUrl);
        s.setSourceDomain(domainOf(sourceUrl));
        s.setOriginalFileName(FileNames.sanitize(fileName, "paper.pdf"));
        return finishStaging(s, bytes);
    }

    private StagedPaper finishStaging(StagedPaper s, byte[] pdf) {
        if (pdf.length > MAX_STAGE_BYTES) {
            s.setStatus(StagedPaper.Status.FAILED);
            s.setErrorMessage("PDF is over the 10 MB limit (" + pdf.length + " bytes); not stored.");
            return staged.save(s);
        }
        String head = new String(pdf, 0, Math.min(pdf.length, 1024), StandardCharsets.ISO_8859_1);
        if (!head.contains("%PDF-")) {
            s.setStatus(StagedPaper.Status.FAILED);
            s.setErrorMessage("Downloaded file is not a valid PDF; not stored.");
            return staged.save(s);
        }
        String hash = sha256(pdf);
        s.setFileHash(hash);
        s.setSizeBytes(pdf.length);
        s.setData(pdf);
        s.setErrorMessage(null);
        // Duplicate detection against the live bank and other staged rows.
        Optional<QuestionPaper> dupPaper = papers.findFirstByFileHashAndStatusNot(hash, QuestionPaper.Status.REJECTED);
        if (dupPaper.isPresent()) {
            s.setStatus(StagedPaper.Status.DUPLICATE);
            s.setDuplicateOf("Question Bank paper #" + dupPaper.get().getId() + " " + dupPaper.get().getTitle());
            s.setVerificationNotes("Exact SHA-256 duplicate of an existing paper. Import blocked.");
            return staged.save(s);
        }
        Optional<StagedPaper> dupStaged = staged.findFirstByFileHashAndStatusNot(hash, StagedPaper.Status.REJECTED);
        if (dupStaged.isPresent() && !dupStaged.get().getId().equals(s.getId())) {
            s.setStatus(StagedPaper.Status.DUPLICATE);
            s.setDuplicateOf("Staged paper #" + dupStaged.get().getId() + " " + dupStaged.get().getTitle());
            s.setVerificationNotes("Exact SHA-256 duplicate of another staged paper. Import blocked.");
            return staged.save(s);
        }
        verifyContent(s, pdf);
        return staged.save(s);
    }

    /**
     * Verify extracted content against proposed metadata. Scanned papers
     * (no text) and keyword conflicts go to NEEDS_REVIEW — never VERIFIED.
     */
    void verifyContent(StagedPaper s, byte[] pdf) {
        PdfTextExtractor.Result r = PdfTextExtractor.extract(pdf);
        s.setExtractionStatus(r.status());
        String text = r.text() == null ? "" : r.text();
        s.setExtractedPreview(text.length() > 2000 ? text.substring(0, 2000) : text);
        if (!PdfTextExtractor.SUCCESS.equals(r.status()) || text.isBlank()) {
            s.setStatus(StagedPaper.Status.NEEDS_REVIEW);
            s.setConfidence(30);
            s.setVerificationNotes("Downloaded from official source but text extraction status is "
                    + r.status() + " (scanned/custom-font or >6MB). Admin must view the PDF "
                    + "(AI OCR Read after import supports ≤5MB) before approving.");
            return;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        List<String> keywords = SUBJECT_KEYWORDS.getOrDefault(s.getSubject(), List.of());
        long hits = keywords.stream().filter(lower::contains).count();
        // Conflict check: a different subject's strong keyword present.
        String conflict = null;
        for (Map.Entry<String, List<String>> e : SUBJECT_KEYWORDS.entrySet()) {
            if (e.getKey().equals(s.getSubject())) continue;
            String other = e.getKey().toLowerCase(Locale.ROOT);
            String mine = String.valueOf(s.getSubject()).toLowerCase(Locale.ROOT);
            // "social science" contains "science": a longer other-subject
            // phrase is a conflict even though the proposed word appears.
            if (lower.contains(other) && (!lower.contains(mine) || other.contains(mine))) {
                conflict = e.getKey();
                break;
            }
        }
        boolean yearSeen = s.getYear() == null || lower.contains(String.valueOf(s.getYear()));
        if (conflict != null) {
            s.setStatus(StagedPaper.Status.NEEDS_REVIEW);
            s.setConfidence(35);
            s.setVerificationNotes("METADATA CONFLICT: content mentions '" + conflict
                    + "' but proposed subject is '" + s.getSubject() + "'. Manual review required.");
        } else if (hits > 0 && yearSeen) {
            s.setStatus(StagedPaper.Status.VERIFIED);
            s.setConfidence(90);
            s.setVerificationNotes("Official source, valid PDF, extracted text matches subject keywords"
                    + (s.getYear() != null ? " and year " + s.getYear() : "") + ".");
        } else {
            s.setStatus(StagedPaper.Status.NEEDS_REVIEW);
            s.setConfidence(50);
            s.setVerificationNotes("Text extracted but subject/year could not be confirmed from content. Manual review required.");
        }
    }

    /** Stream-download from an allowlisted official domain; unzip one PDF. */
    byte[] downloadOfficialPdf(String url) throws Exception {
        URI uri = URI.create(url);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!OFFICIAL_DOMAINS.contains(host) || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new ApiExceptions.BadRequest("Source is not an allowlisted official HTTPS domain: " + host);
        }
        HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMinutes(3))
                .header("User-Agent", "StudyFlowCollector/1.0").GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (r.statusCode() != 200) {
            throw new ApiExceptions.BadRequest("Official source returned HTTP " + r.statusCode() + ".");
        }
        boolean zip = url.toLowerCase(Locale.ROOT).endsWith(".zip");
        try (InputStream in = new BufferedInputStream(r.body())) {
            if (!zip) return readCapped(in, MAX_STAGE_BYTES);
            return extractFirstPdfFromZip(in);
        }
    }

    private byte[] extractFirstPdfFromZip(InputStream in) throws IOException {
        // Stream the bundle (can be 15-70MB) and keep only the first Set-1 PDF.
        CountingInputStream counting = new CountingInputStream(in);
        ZipInputStream zis = new ZipInputStream(counting);
        ZipEntry entry;
        byte[] fallback = null;
        while ((entry = zis.getNextEntry()) != null) {
            if (counting.count > MAX_ZIP_STREAM_BYTES) {
                throw new ApiExceptions.BadRequest("Official ZIP bundle is too large to process safely.");
            }
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (entry.isDirectory() || !name.endsWith(".pdf")) continue;
            byte[] bytes = readCapped(zis, MAX_STAGE_BYTES);
            if (name.contains("-1-1") || name.contains("_1_1") || name.contains("set-1") || name.contains("set_1")) {
                return bytes;
            }
            if (fallback == null) fallback = bytes;
        }
        if (fallback == null) throw new ApiExceptions.BadRequest("No PDF found inside the official ZIP bundle.");
        return fallback;
    }

    private static byte[] readCapped(InputStream in, long cap) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (out.size() + n > cap) {
                throw new ApiExceptions.BadRequest("File exceeds the " + (cap / 1024 / 1024) + " MB safety limit; nothing was stored.");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static final class CountingInputStream extends FilterInputStream {
        long count;
        CountingInputStream(InputStream in) { super(in); }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }
    }

    /* ---------------- Admin decisions ---------------- */

    /** Approve + import atomically; audit who/when. Existing rows untouched. */
    @Transactional
    public StagedPaper approve(Long adminId, Long stagedId) {
        Student admin = requireAdmin(adminId);
        StagedPaper s = staged.findById(stagedId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Staged paper not found."));
        if (s.getStatus() == StagedPaper.Status.APPROVED_IMPORTED) {
            throw new ApiExceptions.Conflict("Already imported as paper #" + s.getImportedPaperId());
        }
        if (s.getStatus() == StagedPaper.Status.DUPLICATE || s.getStatus() == StagedPaper.Status.REJECTED
                || s.getStatus() == StagedPaper.Status.DISCOVERED || s.getStatus() == StagedPaper.Status.FAILED) {
            throw new ApiExceptions.Conflict("Paper in status " + s.getStatus() + " cannot be imported. Download/verify first.");
        }
        if (s.getData() == null || s.getData().length == 0) {
            throw new ApiExceptions.Conflict("No PDF bytes staged; download first.");
        }
        // Re-check duplicate at import time (retry-safe).
        if (papers.findFirstByFileHashAndStatusNot(s.getFileHash(), QuestionPaper.Status.REJECTED).isPresent()) {
            s.setStatus(StagedPaper.Status.DUPLICATE);
            staged.save(s);
            throw new ApiExceptions.Conflict("Exact duplicate already in the Question Bank; import blocked.");
        }
        QuestionPaper p = new QuestionPaper();
        p.setTitle(s.getTitle());
        p.setAcademicLevel(s.getAcademicLevel());
        p.setInstitution(s.getInstitution());
        p.setDepartment(s.getDepartment());
        p.setClassLevel(s.getClassLevel());
        p.setSemester(s.getSemester());
        p.setSubject(s.getSubject() == null ? "General" : s.getSubject());
        p.setSubjectCode(s.getSubjectCode());
        p.setExamType(s.getExamType() == null ? "ANNUAL" : s.getExamType());
        p.setYear(s.getYear() == null ? java.time.Year.now().getValue() : s.getYear());
        p.setFileName(FileNames.sanitize(s.getOriginalFileName(), "paper.pdf").replaceAll("(?i)\\.zip$", ".pdf"));
        p.setContentType("application/pdf");
        p.setSizeBytes(s.getData().length);
        p.setData(s.getData());
        p.setUploadedBy(admin);
        p.setVerified(true);
        p.setStatus(QuestionPaper.Status.APPROVED);
        p.setBoard(s.getBoard());
        p.setSourceUrl(s.getSourceUrl());
        p.setRegulation(s.getRegulation());
        p.setFileHash(s.getFileHash());
        PdfTextExtractor.Result r = PdfTextExtractor.extract(s.getData());
        p.setExtractedText(r.text());
        p.setExtractionStatus(r.status());
        p.setExtractionMessage(r.message());
        p.setPageEstimate(r.pageEstimate());
        p.setExtractedQuestionsJson("[]");
        p.setExtractedAt(Instant.now());
        papers.save(p);
        s.setStatus(StagedPaper.Status.APPROVED_IMPORTED);
        s.setImportedPaperId(p.getId());
        s.setDecidedById(admin.getId());
        s.setDecidedAt(Instant.now());
        log.info("Collector: admin {} approved staged {} -> paper {}", admin.getId(), s.getId(), p.getId());
        return staged.save(s);
    }

    @Transactional
    public StagedPaper reject(Long adminId, Long stagedId) {
        Student admin = requireAdmin(adminId);
        StagedPaper s = staged.findById(stagedId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Staged paper not found."));
        if (s.getStatus() == StagedPaper.Status.APPROVED_IMPORTED) {
            throw new ApiExceptions.Conflict("Already imported; rejection cannot delete the live paper.");
        }
        s.setStatus(StagedPaper.Status.REJECTED);
        s.setDecidedById(admin.getId());
        s.setDecidedAt(Instant.now());
        return staged.save(s);
    }

    @Transactional
    public StagedPaper markReview(Long adminId, Long stagedId) {
        requireAdmin(adminId);
        StagedPaper s = staged.findById(stagedId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Staged paper not found."));
        s.setStatus(StagedPaper.Status.NEEDS_REVIEW);
        return staged.save(s);
    }

    /* ---------------- Listing + dashboard ---------------- */

    public List<StagedPaper> list(Long adminId, String board, String status, String q,
                                 Integer classLevel, Integer year) {
        requireAdmin(adminId);
        return staged.findAllByOrderByCreatedAtDesc().stream()
                .filter(s -> board == null || board.isBlank() || s.getBoard().equalsIgnoreCase(board))
                .filter(s -> status == null || status.isBlank() || s.getStatus().name().equalsIgnoreCase(status))
                .filter(s -> classLevel == null || classLevel.equals(s.getClassLevel()))
                .filter(s -> year == null || year.equals(s.getYear()))
                .filter(s -> q == null || q.isBlank()
                        || s.getTitle().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))
                        || String.valueOf(s.getSubject()).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))
                .toList();
    }

    public Map<String, Object> dashboard(Long adminId) {
        requireAdmin(adminId);
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (StagedPaper.Status st : StagedPaper.Status.values()) byStatus.put(st.name(), staged.countByStatus(st));
        out.put("byStatus", byStatus);
        Map<String, Long> byBoard = new LinkedHashMap<>();
        for (String b : List.of("CBSE", "TN State Board", "Anna University", "ICSE/ISC")) {
            byBoard.put(b, staged.countByBoardIgnoreCase(b));
        }
        out.put("byBoard", byBoard);
        out.put("total", staged.count());
        return out;
    }

    public byte[] stagedPdf(Long adminId, Long stagedId) {
        requireAdmin(adminId);
        StagedPaper s = staged.findById(stagedId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Staged paper not found."));
        if (s.getData() == null) throw new ApiExceptions.NotFound("PDF not downloaded yet.");
        return s.getData();
    }

    static String domainOf(String url) {
        try {
            return url == null ? null : URI.create(url).getHost();
        } catch (Exception e) {
            return null;
        }
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
