package com.studyflow.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.BankQuestion;
import com.studyflow.model.PaperBookmark;
import com.studyflow.model.PaperViewHistory;
import com.studyflow.model.PaperReport;
import com.studyflow.model.QuestionPaper;
import com.studyflow.model.QuizAttempt;
import com.studyflow.model.Student;
import com.studyflow.repository.BankQuestionRepository;
import com.studyflow.repository.PaperBookmarkRepository;
import com.studyflow.repository.PaperViewHistoryRepository;
import com.studyflow.repository.PaperReportRepository;
import com.studyflow.repository.QuestionPaperRepository;
import com.studyflow.repository.QuizAttemptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Question Bank & Previous Year Papers.
 * Papers: only teacher+admin can upload (verified & approved instantly);
 * students can view/download/AI-read but uploading returns 403.
 * Practice questions: student contributions stay PENDING until admin approval.
 * Files live as BLOBs in the database, so they survive restarts/redeploys.
 */
@Service
public class QuestionBankService {

    private static final long MAX_FILE = 10L * 1024 * 1024;
    private static final long MAX_OCR_FILE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/webp");
    private static final Set<String> EXAM_TYPES = Set.of(
            "TERM", "MIDTERM", "ANNUAL", "MODEL", "INTERNAL", "UNIVERSITY", "OTHER");

    private final QuestionPaperRepository papers;
    private final BankQuestionRepository questions;
    private final QuizAttemptRepository attempts;
    private final PaperBookmarkRepository bookmarks;
    private final PaperViewHistoryRepository viewHistory;
    private final PaperReportRepository reports;
    private final AuthService auth;
    private final AiService ai;
    private final OcrUsageLimiter ocrLimiter;
    private final ObjectMapper json;

    public QuestionBankService(QuestionPaperRepository papers, BankQuestionRepository questions,
                               QuizAttemptRepository attempts, PaperBookmarkRepository bookmarks,
                               PaperViewHistoryRepository viewHistory, PaperReportRepository reports,
                               AuthService auth, AiService ai, OcrUsageLimiter ocrLimiter, ObjectMapper json) {
        this.papers = papers;
        this.questions = questions;
        this.attempts = attempts;
        this.bookmarks = bookmarks;
        this.viewHistory = viewHistory;
        this.reports = reports;
        this.auth = auth;
        this.ai = ai;
        this.ocrLimiter = ocrLimiter;
        this.json = json;
    }

    /* ---------------- Papers ---------------- */

    @Transactional
    public Dtos.PaperDto uploadPaper(Long userId, MultipartFile file, String title,
                                     String academicLevel, String institution, String department,
                                     Integer classLevel, String course, Integer semester,
                                     String subject, String subjectCode, String examType, Integer year,
                                     String board, String sourceUrl, String regulation) {
        Student user = auth.requireStudent(userId);
        if (user.getRole() == Student.Role.STUDENT) {
            throw new ApiExceptions.Forbidden("Only teachers and admin can upload question papers.");
        }
        if (file == null || file.isEmpty()) throw new ApiExceptions.BadRequest("Please choose a PDF or image file.");
        if (file.getSize() > MAX_FILE) throw new ApiExceptions.BadRequest("File is too large. Please upload under 10 MB.");
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_TYPES.contains(type)) {
            throw new ApiExceptions.BadRequest("Only PDF, PNG, JPG or WebP files are allowed.");
        }
        FileNames.requireExtensionMatchesType(file.getOriginalFilename(), type);
        String level = normLevel(academicLevel);
        if (subject == null || subject.isBlank()) throw new ApiExceptions.BadRequest("Please enter the subject.");
        String exam = examType == null ? "OTHER" : examType.trim().toUpperCase();
        if (!EXAM_TYPES.contains(exam)) throw new ApiExceptions.BadRequest("Please choose a valid exam type.");
        int yr = year == null ? java.time.Year.now().getValue() : year;
        if (yr < 1990 || yr > 2100) throw new ApiExceptions.BadRequest("Please enter a valid year.");
        if ("SCHOOL".equals(level) && classLevel != null && (classLevel < 6 || classLevel > 12)) {
            throw new ApiExceptions.BadRequest("School class must be between 6 and 12.");
        }
        QuestionPaper p = new QuestionPaper();
        p.setTitle(title == null || title.isBlank()
                ? subject.trim() + " " + exam + " " + yr : title.trim());
        p.setAcademicLevel(level);
        p.setInstitution(blankToNull(institution));
        p.setDepartment(blankToNull(department));
        p.setClassLevel("SCHOOL".equals(level) ? classLevel : null);
        p.setCourse("COLLEGE".equals(level) ? blankToNull(course) : null);
        p.setSemester("COLLEGE".equals(level) ? semester : null);
        p.setSubject(subject.trim());
        p.setSubjectCode(blankToNull(subjectCode));
        p.setExamType(exam);
        p.setYear(yr);
        p.setFileName(FileNames.sanitize(file.getOriginalFilename(), "paper.pdf"));
        p.setContentType(type);
        p.setSizeBytes(file.getSize());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiExceptions.BadRequest("Could not read the uploaded file. Please try again.");
        }
        // Duplicate detection: exact same file already in the bank -> 409.
        String hash = sha256(bytes);
        papers.findFirstByFileHashAndStatusNot(hash, QuestionPaper.Status.REJECTED)
                .ifPresent(existing -> {
                    throw new ApiExceptions.Conflict("This exact file is already in the Question Bank as \""
                            + existing.getTitle() + "\" (" + existing.getSubject() + ", "
                            + existing.getYear() + "). Duplicate upload blocked.");
                });
        p.setData(bytes);
        p.setFileHash(hash);
        p.setBoard(blankToNull(board));
        String src = blankToNull(sourceUrl);
        if (src != null && !(src.startsWith("https://") || src.startsWith("http://"))) {
            throw new ApiExceptions.BadRequest("Source URL must start with http:// or https://");
        }
        p.setSourceUrl(src);
        p.setRegulation(blankToNull(regulation));
        extractInto(p);
        p.setUploadedBy(user);
        boolean trusted = user.getRole() == Student.Role.TEACHER || user.getRole() == Student.Role.ADMIN;
        p.setVerified(trusted);
        p.setStatus(trusted ? QuestionPaper.Status.APPROVED : QuestionPaper.Status.PENDING);
        return toDto(papers.save(p));
    }

    /** Session dropdown -> title words. APR_MAY matches Apr/April/May titles,
     *  NOV_DEC matches Nov/November/Dec/December titles; anything else = no filter. */
    static String[] sessionPattern(String session) {
        if (session == null) return new String[]{null, null};
        return switch (session.trim().toUpperCase()) {
            case "APR_MAY" -> new String[]{"apr", "may"};
            case "NOV_DEC" -> new String[]{"nov", "dec"};
            default -> new String[]{null, null};
        };
    }

    /** Lower is better: exact subject, then subject contains, then title contains. */
    private static int relevance(QuestionPaperRepository.PaperSummary p, String needle) {
        String subject = p.getSubject() == null ? "" : p.getSubject().toLowerCase();
        if (subject.equals(needle)) return 0;
        if (subject.startsWith(needle)) return 1;
        if (subject.contains(needle)) return 2;
        String title = p.getTitle() == null ? "" : p.getTitle().toLowerCase();
        if (title.contains(needle)) return 3;
        return 4;
    }

    @Transactional(readOnly = true)
    public Dtos.PaperPageDto searchPapers(Long userId, String q, String level, Integer classLevel,
                                          String department, Integer semester, String examType,
                                          Integer year, String subject, String sort, Boolean bookmarkedOnly,
                                          String board, Integer page, Integer size, String subjectCode,
                                          String session, String regulation) {
        auth.requireStudent(userId);
        String[] sess = sessionPattern(session);
        List<QuestionPaperRepository.PaperSummary> found = papers.search(QuestionPaper.Status.APPROVED,
                blankToNull(q), level == null ? null : normLevel(level), classLevel,
                blankToNull(department), semester,
                examType == null ? null : examType.trim().toUpperCase(), year, blankToNull(subject),
                blankToNull(board), blankToNull(subjectCode), sess[0], sess[1], blankToNull(regulation));
        Comparator<QuestionPaperRepository.PaperSummary> cmp = "popular".equalsIgnoreCase(sort)
                ? Comparator.comparingLong((QuestionPaperRepository.PaperSummary p) -> p.getDownloadCount() + p.getViewCount()).reversed()
                : Comparator.comparing(QuestionPaperRepository.PaperSummary::getCreatedAt).reversed();
        String query = blankToNull(q);
        if (query != null) {
            String needle = query.toLowerCase();
            cmp = Comparator.comparingInt((QuestionPaperRepository.PaperSummary p) -> relevance(p, needle)).thenComparing(cmp);
        }
        Set<Long> marked = bookmarkedIds(userId);
        List<QuestionPaperRepository.PaperSummary> all = found.stream()
                .filter(paper -> !Boolean.TRUE.equals(bookmarkedOnly) || marked.contains(paper.getId()))
                .sorted(cmp).toList();
        int pg = page == null || page < 0 ? 0 : page;
        int sz = size == null || size < 1 ? 20 : Math.min(size, 100);
        int from = Math.min(pg * sz, all.size());
        int to = Math.min(from + sz, all.size());
        int totalPages = (int) Math.ceil((double) all.size() / sz);
        return new Dtos.PaperPageDto(
                all.subList(from, to).stream().map(paper -> toDto(paper, marked, null)).toList(),
                all.size(), pg, sz, totalPages);
    }

    /* ---------------- Report incorrect paper (QB audit) ---------------- */

    @Transactional
    public Dtos.PaperReportDto reportPaper(Long userId, Long paperId, String reason) {
        Student user = auth.requireStudent(userId);
        QuestionPaper paper = visiblePaper(userId, paperId);
        PaperReport r = new PaperReport();
        r.setPaper(paper);
        r.setReportedBy(user);
        r.setReason(reason.trim());
        return toDto(reports.save(r));
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperReportDto> paperReports(Long userId) {
        requireAdmin(userId);
        return reports.findAllByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    @Transactional
    public Dtos.PaperReportDto resolveReport(Long userId, Long reportId) {
        requireAdmin(userId);
        PaperReport r = reports.findById(reportId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Report not found."));
        r.setStatus(PaperReport.Status.RESOLVED);
        r.setResolvedAt(java.time.Instant.now());
        return toDto(reports.save(r));
    }

    private Dtos.PaperReportDto toDto(PaperReport r) {
        return new Dtos.PaperReportDto(r.getId(), r.getPaper().getId(), r.getPaper().getTitle(),
                r.getReportedBy().getName(), r.getReason(), r.getStatus().name(), r.getCreatedAt());
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            return null;
        }
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperDto> myPapers(Long userId) {
        auth.requireStudent(userId);
        Set<Long> marked = bookmarkedIds(userId);
        return papers.summariesByUploader(userId).stream()
                .map(paper -> toDto(paper, marked, null)).toList();
    }

    public record PaperFile(byte[] data, String contentType, String fileName) {
    }

    @Transactional
    public PaperFile paperFile(Long userId, Long paperId, boolean download) {
        Student user = auth.requireStudent(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found."));
        boolean canSee = p.getStatus() == QuestionPaper.Status.APPROVED
                || p.getUploadedBy().getId().equals(userId)
                || user.getRole() == Student.Role.ADMIN;
        if (!canSee) throw new ApiExceptions.NotFound("Paper not found.");
        if (download) p.setDownloadCount(p.getDownloadCount() + 1);
        else p.setViewCount(p.getViewCount() + 1);
        papers.save(p);
        recordView(user, p);
        return new PaperFile(p.getData(), p.getContentType(), p.getFileName());
    }

    @Transactional
    public void deletePaper(Long userId, Long paperId) {
        Student user = auth.requireStudent(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found."));
        if (!p.getUploadedBy().getId().equals(userId) && user.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only the uploader or an admin can remove this paper.");
        }
        bookmarks.deleteByPaperId(paperId);
        viewHistory.deleteByPaperId(paperId);
        reports.deleteByPaperId(paperId);
        papers.delete(p);
    }

    /* ---------------- Bookmarks & recently viewed (Section 2) ---------------- */

    private Set<Long> bookmarkedIds(Long userId) {
        return bookmarks.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(b -> b.getPaper().getId()).collect(Collectors.toSet());
    }

    /** Toggle a bookmark on a paper the user can see. Own-only. */
    @Transactional
    public Dtos.BookmarkToggleDto toggleBookmark(Long userId, Long paperId) {
        Student user = auth.requireStudent(userId);
        QuestionPaper p = visiblePaper(userId, paperId);
        Optional<PaperBookmark> existing = bookmarks.findByUserIdAndPaperId(userId, paperId);
        if (existing.isPresent()) {
            bookmarks.delete(existing.get());
            return new Dtos.BookmarkToggleDto(paperId, false);
        }
        PaperBookmark b = new PaperBookmark();
        b.setUser(user);
        b.setPaper(p);
        bookmarks.save(b);
        return new Dtos.BookmarkToggleDto(paperId, true);
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperDto> myBookmarks(Long userId) {
        Student user = auth.requireStudent(userId);
        List<Long> ids = bookmarks.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(b -> b.getPaper().getId()).toList();
        if (ids.isEmpty()) return List.of();
        Map<Long, QuestionPaperRepository.PaperSummary> byId = new java.util.HashMap<>();
        papers.summariesByIds(ids).forEach(paper -> byId.put(paper.getId(), paper));
        return ids.stream().map(byId::get).filter(java.util.Objects::nonNull)
                .filter(paper -> canSee(user, paper))
                .map(paper -> toDto(paper, Set.of(paper.getId()), null)).toList();
    }

    /** Record a view/download/text-open; keep only the 20 most recent per user. */
    private void recordView(Student user, QuestionPaper p) {
        PaperViewHistory h = viewHistory.findByUserIdAndPaperId(user.getId(), p.getId())
                .orElseGet(() -> {
                    PaperViewHistory n = new PaperViewHistory();
                    n.setUser(user);
                    n.setPaper(p);
                    return n;
                });
        h.setLastViewedAt(java.time.Instant.now());
        viewHistory.save(h);
        List<PaperViewHistory> all = viewHistory.findByUserIdOrderByLastViewedAtDesc(user.getId());
        if (all.size() > 20) {
            viewHistory.deleteAll(all.subList(20, all.size()));
        }
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperDto> recentlyViewed(Long userId) {
        Student user = auth.requireStudent(userId);
        Set<Long> marked = bookmarkedIds(userId);
        List<PaperViewHistory> history = viewHistory.findByUserIdOrderByLastViewedAtDesc(userId)
                .stream().limit(20).toList();
        if (history.isEmpty()) return List.of();
        Map<Long, QuestionPaperRepository.PaperSummary> byId = new java.util.HashMap<>();
        papers.summariesByIds(history.stream().map(h -> h.getPaper().getId()).toList())
                .forEach(paper -> byId.put(paper.getId(), paper));
        return history.stream()
                .filter(h -> byId.containsKey(h.getPaper().getId()) && canSee(user, byId.get(h.getPaper().getId())))
                .map(h -> toDto(byId.get(h.getPaper().getId()), marked, h.getLastViewedAt())).toList();
    }

    private boolean canSee(Student user, QuestionPaper p) {
        return p.getStatus() == QuestionPaper.Status.APPROVED
                || p.getUploadedBy().getId().equals(user.getId())
                || user.getRole() == Student.Role.ADMIN;
    }

    private boolean canSee(Student user, QuestionPaperRepository.PaperSummary p) {
        return p.getStatus() == QuestionPaper.Status.APPROVED
                || p.getUploadedById().equals(user.getId())
                || user.getRole() == Student.Role.ADMIN;
    }

    /* ---------------- Practice questions ---------------- */

    @Transactional
    public Dtos.BankQuestionDto addQuestion(Long userId, Dtos.BankQuestionRequest req) {
        Student user = auth.requireStudent(userId);
        String difficulty = req.difficulty().trim().toUpperCase();
        if (!Set.of("EASY", "MEDIUM", "HARD").contains(difficulty)) {
            throw new ApiExceptions.BadRequest("Difficulty must be easy, medium or hard.");
        }
        String type = req.type().trim().toUpperCase();
        if (!Set.of("MCQ", "SHORT", "LONG").contains(type)) {
            throw new ApiExceptions.BadRequest("Type must be MCQ, short or long.");
        }
        List<String> options = req.options() == null ? List.of()
                : req.options().stream().filter(o -> o != null && !o.isBlank()).map(String::trim).toList();
        if ("MCQ".equals(type) && options.size() < 2) {
            throw new ApiExceptions.BadRequest("MCQ questions need at least 2 options.");
        }
        BankQuestion b = new BankQuestion();
        b.setSubject(req.subject().trim());
        b.setTopic(blankToNull(req.topic()));
        b.setAcademicLevel(normLevel(req.academicLevel()));
        b.setClassLevel(req.classLevel());
        b.setSemester(req.semester());
        b.setDifficulty(difficulty);
        b.setType(type);
        b.setQuestionText(req.questionText().trim());
        try {
            b.setOptionsJson(options.isEmpty() ? null : json.writeValueAsString(options));
        } catch (Exception e) {
            throw new ApiExceptions.BadRequest("Options could not be saved.");
        }
        b.setCorrectAnswer(blankToNull(req.correctAnswer()));
        b.setExplanation(blankToNull(req.explanation()));
        b.setYear(req.year());
        b.setCreatedBy(user);
        boolean trusted = user.getRole() == Student.Role.TEACHER || user.getRole() == Student.Role.ADMIN;
        b.setVerified(trusted);
        b.setStatus(trusted ? BankQuestion.Status.APPROVED : BankQuestion.Status.PENDING);
        return toDto(questions.save(b));
    }

    @Transactional(readOnly = true)
    public List<Dtos.BankQuestionDto> searchQuestions(Long userId, String q, String level,
                                                      String subject, String topic, String difficulty,
                                                      String type, Integer year, Integer classLevel,
                                                      Integer semester) {
        auth.requireStudent(userId);
        return questions.search(BankQuestion.Status.APPROVED, blankToNull(q),
                        level == null ? null : normLevel(level), blankToNull(subject), blankToNull(topic),
                        difficulty == null ? null : difficulty.trim().toUpperCase(),
                        type == null ? null : type.trim().toUpperCase(), year, classLevel, semester)
                .stream().limit(200).map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<Dtos.BankQuestionDto> myQuestions(Long userId) {
        auth.requireStudent(userId);
        return questions.findByCreatedByIdOrderByCreatedAtDesc(userId).stream().map(this::toDto).toList();
    }

    @Transactional
    public void deleteQuestion(Long userId, Long questionId) {
        Student user = auth.requireStudent(userId);
        BankQuestion b = questions.findById(questionId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Question not found."));
        if (!b.getCreatedBy().getId().equals(userId) && user.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only the creator or an admin can remove this question.");
        }
        questions.delete(b);
    }

    /* ---------------- Quiz practice ---------------- */

    @Transactional(readOnly = true)
    public List<Dtos.BankQuestionDto> startQuiz(Long userId, Dtos.QuizStartRequest req) {
        auth.requireStudent(userId);
        int count = req.count() == null ? 10 : Math.max(1, Math.min(50, req.count()));
        List<BankQuestion> pool = new ArrayList<>(questions.search(BankQuestion.Status.APPROVED,
                null, null, blankToNull(req.subject()), null,
                req.difficulty() == null ? null : req.difficulty().trim().toUpperCase(),
                "MCQ", null, null, null));
        Collections.shuffle(pool);
        // Hide correct answers during the quiz.
        return pool.stream().limit(count).map(b -> {
            Dtos.BankQuestionDto d = toDto(b);
            return new Dtos.BankQuestionDto(d.id(), d.subject(), d.topic(), d.academicLevel(),
                    d.classLevel(), d.semester(), d.difficulty(), d.type(), d.questionText(),
                    d.options(), null, null, d.year(), d.createdByName(), d.createdById(),
                    d.verified(), d.status(), d.createdAt());
        }).toList();
    }

    @Transactional
    public Dtos.QuizResultDto submitQuiz(Long userId, Dtos.QuizSubmitRequest req) {
        Student user = auth.requireStudent(userId);
        if (req.answers() == null || req.answers().isEmpty()) {
            throw new ApiExceptions.BadRequest("No answers to submit.");
        }
        int correct = 0;
        List<String> review = new ArrayList<>();
        for (Dtos.QuizAnswer a : req.answers()) {
            BankQuestion b = questions.findById(a.questionId()).orElse(null);
            if (b == null) continue;
            boolean ok = b.getCorrectAnswer() != null && a.answer() != null
                    && b.getCorrectAnswer().trim().equalsIgnoreCase(a.answer().trim());
            if (ok) correct++;
            review.add((ok ? "✅ " : "❌ ") + b.getQuestionText()
                    + " — Correct answer: " + (b.getCorrectAnswer() == null ? "-" : b.getCorrectAnswer())
                    + (b.getExplanation() == null ? "" : " (" + b.getExplanation() + ")"));
        }
        int total = review.size();
        if (total == 0) throw new ApiExceptions.BadRequest("No valid questions in this quiz.");
        double percent = Math.round(correct * 1000.0 / total) / 10.0;
        QuizAttempt attempt = new QuizAttempt();
        attempt.setUser(user);
        attempt.setSubject(blankToNull(req.subject()));
        attempt.setDifficulty(req.difficulty() == null ? null : req.difficulty().trim().toUpperCase());
        attempt.setTotal(total);
        attempt.setCorrect(correct);
        attempt.setPercent(percent);
        attempts.save(attempt);
        return new Dtos.QuizResultDto(attempt.getId(), total, correct, percent, review);
    }

    @Transactional(readOnly = true)
    public List<Dtos.QuizAttemptDto> quizHistory(Long userId) {
        auth.requireStudent(userId);
        return attempts.findTop20ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(a -> new Dtos.QuizAttemptDto(a.getId(), a.getSubject(), a.getDifficulty(),
                        a.getTotal(), a.getCorrect(), a.getPercent(), a.getCreatedAt()))
                .toList();
    }

    /* ---------------- Admin moderation ---------------- */

    @Transactional(readOnly = true)
    public Map<String, Object> pendingForAdmin(Long userId) {
        requireAdmin(userId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("papers", papers.summariesByStatus(QuestionPaper.Status.PENDING)
                .stream().map(paper -> toDto(paper, Set.of(), null)).toList());
        out.put("questions", questions.findByStatusOrderByCreatedAtDesc(BankQuestion.Status.PENDING)
                .stream().map(this::toDto).toList());
        return out;
    }

    @Transactional
    public Dtos.PaperDto moderatePaper(Long userId, Long paperId, String action) {
        requireAdmin(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found."));
        if ("approve".equalsIgnoreCase(action)) {
            p.setStatus(QuestionPaper.Status.APPROVED);
            p.setVerified(true);
        } else if ("reject".equalsIgnoreCase(action)) {
            p.setStatus(QuestionPaper.Status.REJECTED);
            p.setVerified(false);
        } else {
            throw new ApiExceptions.BadRequest("Action must be approve or reject.");
        }
        return toDto(papers.save(p));
    }

    /** Admin: load one paper's metadata by id (summary projection, no PDF bytes). */
    @Transactional(readOnly = true)
    public Dtos.PaperDto adminGetPaper(Long userId, Long paperId) {
        requireAdmin(userId);
        return papers.summariesByIds(List.of(paperId)).stream().findFirst()
                .map(paper -> toDto(paper, Set.of(), null))
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found. Check the paper ID."));
    }

    /** Admin metadata correction: title/subject/board/class/dept/sem/year/regulation.
     *  PDF file, hash, status and uploader are never changed here. */
    @Transactional
    public Dtos.PaperDto adminUpdatePaperMetadata(Long userId, Long paperId,
                                                  Dtos.AdminPaperMetadataRequest req) {
        requireAdmin(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found. Check the paper ID."));
        String level = req.academicLevel() == null || req.academicLevel().isBlank()
                ? p.getAcademicLevel() : normLevel(req.academicLevel());
        if (req.classLevel() != null && (req.classLevel() < 10 || req.classLevel() > 12))
            throw new ApiExceptions.BadRequest("Class must be 10, 11 or 12.");
        if (req.semester() != null && (req.semester() < 1 || req.semester() > 8))
            throw new ApiExceptions.BadRequest("Semester must be 1 to 8.");
        if (req.year() != null && (req.year() < 2000 || req.year() > 2035))
            throw new ApiExceptions.BadRequest("Year looks wrong. Check the examination year.");
        String source = blankToNull(req.sourceUrl());
        if (source != null && !source.startsWith("http://") && !source.startsWith("https://"))
            throw new ApiExceptions.BadRequest("Source URL must start with http:// or https://");
        p.setTitle(req.title().trim());
        p.setSubject(req.subject().trim());
        p.setSubjectCode(blankToNull(req.subjectCode()));
        p.setBoard(blankToNull(req.board()));
        p.setAcademicLevel(level);
        p.setClassLevel(req.classLevel());
        p.setDepartment(blankToNull(req.department()));
        p.setSemester(req.semester());
        if (req.year() != null) p.setYear(req.year());
        p.setRegulation(blankToNull(req.regulation()));
        p.setInstitution(blankToNull(req.institution()));
        if (req.examType() != null && !req.examType().isBlank()) p.setExamType(req.examType().trim());
        p.setSourceUrl(source);
        return toDto(papers.save(p));
    }

    @Transactional
    public Dtos.BankQuestionDto moderateQuestion(Long userId, Long questionId, String action) {
        requireAdmin(userId);
        BankQuestion b = questions.findById(questionId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Question not found."));
        if ("approve".equalsIgnoreCase(action)) {
            b.setStatus(BankQuestion.Status.APPROVED);
            b.setVerified(true);
        } else if ("reject".equalsIgnoreCase(action)) {
            b.setStatus(BankQuestion.Status.REJECTED);
            b.setVerified(false);
        } else {
            throw new ApiExceptions.BadRequest("Action must be approve or reject.");
        }
        return toDto(questions.save(b));
    }

    /* ---------------- AI exam prep ----------------
       Honest scope: PDF text extraction is not available (no PDF library),
       so AI works from paper/question metadata + topics the user provides,
       plus real counts from the question bank. */

    public Dtos.AiExamPrepResponse aiPracticeQuestions(Long userId, Dtos.AiExamPrepRequest req) {
        auth.requireStudent(userId);
        String context = contextLine(req);
        String prompt = "Generate 10 exam practice questions with answers for " + context
                + (req.topic() == null || req.topic().isBlank() ? "" : ", topic: " + req.topic())
                + ". Mix MCQ and short questions. Simple English. Number them.";
        return ai.generate(prompt)
                .map(t -> new Dtos.AiExamPrepResponse(t, true))
                .orElseGet(() -> new Dtos.AiExamPrepResponse(fallbackQuestions(req), false));
    }

    public Dtos.AiExamPrepResponse aiExplain(Long userId, Dtos.AiExamPrepRequest req) {
        auth.requireStudent(userId);
        if (req.question() == null || req.question().isBlank()) {
            throw new ApiExceptions.BadRequest("Please paste the question to explain.");
        }
        String prompt = "Explain this exam question and its answer in very simple English, step by step:\n"
                + req.question().trim();
        return ai.generate(prompt)
                .map(t -> new Dtos.AiExamPrepResponse(t, true))
                .orElseGet(() -> new Dtos.AiExamPrepResponse(
                        "AI is not configured yet. Tip: break the question into small parts, "
                                + "find what it asks, recall the formula/definition for "
                                + req.subject() + ", then answer step by step. "
                                + "Ask in the AI Assistant tab once AI is enabled.", false));
    }

    @Transactional(readOnly = true)
    public Dtos.AiExamPrepResponse aiRepeatedTopics(Long userId, Dtos.AiExamPrepRequest req) {
        auth.requireStudent(userId);
        List<BankQuestion> pool = questions.search(BankQuestion.Status.APPROVED, null, null,
                req.subject().trim(), null, null, null, null, null, null);
        Map<String, Long> topicCounts = pool.stream()
                .collect(Collectors.groupingBy(
                        b -> b.getTopic() == null || b.getTopic().isBlank() ? "General" : b.getTopic(),
                        Collectors.counting()));
        List<Map.Entry<String, Long>> top = topicCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(10).toList();
        long paperCount = papers.search(QuestionPaper.Status.APPROVED, null, null, null, null,
                null, null, null, req.subject().trim(), null, null, null, null, null).size();
        String stats = "Subject: " + req.subject() + ". Approved papers in bank: " + paperCount
                + ". Approved questions: " + pool.size() + ". Topic frequency: "
                + (top.isEmpty() ? "no topic data yet" : top.stream()
                        .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", ")));
        String prompt = "Based on this real question-bank data, tell the student which topics repeat "
                + "most and what to revise first. Be honest if data is small. Simple English.\n" + stats;
        return ai.generate(prompt)
                .map(t -> new Dtos.AiExamPrepResponse(t + "\n\n📊 Data used: " + stats, true))
                .orElseGet(() -> new Dtos.AiExamPrepResponse(
                        "📊 Repeated-topic report (from real bank data)\n" + stats
                                + "\n\nRevise the highest-count topics first. "
                                + (pool.size() < 10
                                        ? "Note: data is still small — upload more papers/questions for better prediction."
                                        : "These topics appear most often in the bank."), false));
    }

    public Dtos.AiExamPrepResponse aiMockTest(Long userId, Dtos.AiExamPrepRequest req) {
        auth.requireStudent(userId);
        String prompt = "Create a mock test for " + contextLine(req)
                + (req.topic() == null || req.topic().isBlank() ? "" : ", topic: " + req.topic())
                + ". 15 MCQ questions, 4 options each. Put the answer key at the very end. Simple English.";
        return ai.generate(prompt)
                .map(t -> new Dtos.AiExamPrepResponse(t, true))
                .orElseGet(() -> new Dtos.AiExamPrepResponse(
                        "AI mock test needs the AI key. Meanwhile use Mock Test tab quiz from the "
                                + "question bank, or practice these:\n" + fallbackQuestions(req), false));
    }

    private String fallbackQuestions(Dtos.AiExamPrepRequest req) {
        List<BankQuestion> pool = questions.search(BankQuestion.Status.APPROVED, null, null,
                req.subject().trim(), blankToNull(req.topic()), null, null, null, null, null);
        if (!pool.isEmpty()) {
            StringBuilder sb = new StringBuilder("Practice questions from the bank for "
                    + req.subject() + ":\n");
            pool.stream().limit(10).forEach(b -> sb.append("\n• ").append(b.getQuestionText())
                    .append(b.getCorrectAnswer() == null ? "" : "\n  Answer: " + b.getCorrectAnswer()));
            return sb.toString();
        }
        return "No bank questions for " + req.subject() + " yet, and AI is not configured. "
                + "Add questions in Practice Questions, or enable the AI key for generated questions.";
    }

    private String contextLine(Dtos.AiExamPrepRequest req) {
        StringBuilder sb = new StringBuilder("subject ").append(req.subject());
        if (req.semester() != null) sb.append(", semester ").append(req.semester());
        if (req.classLevel() != null) sb.append(", class ").append(req.classLevel());
        return sb.toString();
    }

    /* ---------------- AI PDF Reader ---------------- */

    /** Extract text once and cache it on the paper (never re-extract unnecessarily). */
    private void extractInto(QuestionPaper p) {
        if (!"application/pdf".equals(p.getContentType())) {
            p.setExtractedText("");
            p.setExtractionStatus(PdfTextExtractor.FAILED);
            p.setExtractionMessage("Image upload: use AI OCR Read in the paper reader "
                    + "(Gemini vision, up to 5 attempts per user per day). OCR success is "
                    + "reported only when text extraction actually succeeds; the original "
                    + "file stays saved and downloadable either way.");
            p.setPageEstimate(1);
            p.setExtractedQuestionsJson("[]");
            p.setExtractedAt(java.time.Instant.now());
            return;
        }
        PdfTextExtractor.Result r = PdfTextExtractor.extract(p.getData());
        p.setExtractedText(r.text());
        p.setExtractionStatus(r.status());
        p.setExtractionMessage(r.message());
        p.setPageEstimate(r.pageEstimate());
        try {
            p.setExtractedQuestionsJson(json.writeValueAsString(
                    PdfTextExtractor.splitQuestions(r.text())));
        } catch (Exception e) {
            p.setExtractedQuestionsJson("[]");
        }
        p.setExtractedAt(java.time.Instant.now());
    }

    private QuestionPaper visiblePaper(Long userId, Long paperId) {
        Student user = auth.requireStudent(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found."));
        boolean canSee = p.getStatus() == QuestionPaper.Status.APPROVED
                || p.getUploadedBy().getId().equals(userId)
                || user.getRole() == Student.Role.ADMIN;
        if (!canSee) throw new ApiExceptions.NotFound("Paper not found.");
        return p;
    }

    private List<String> extractedQuestions(QuestionPaper p) {
        if (p.getExtractedQuestionsJson() == null) return List.of();
        try {
            return json.readValue(p.getExtractedQuestionsJson(),
                    new TypeReference<List<String>>() {
                    });
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Extracted text + questions for review. Lazily extracts old papers once, then caches. */
    @Transactional
    public Dtos.PaperTextDto paperText(Long userId, Long paperId) {
        QuestionPaper p = visiblePaper(userId, paperId);
        recordView(auth.requireStudent(userId), p);
        if (p.getExtractionStatus() == null) {
            extractInto(p);
            papers.save(p);
        }
        return new Dtos.PaperTextDto(p.getId(), p.getTitle(), p.getSubject(), p.getYear(),
                p.getExtractionStatus(), p.getExtractionMessage(), p.getPageEstimate(),
                p.getExtractedText() == null ? "" : p.getExtractedText(),
                extractedQuestions(p));
    }

    /**
     * AI OCR Read for scanned papers (manual button, quota-safe).
     * Uses Gemini vision when configured; honest message otherwise.
     */
    @Transactional
    public Dtos.PaperTextDto ocrRead(Long userId, Long paperId) {
        QuestionPaper p = visiblePaper(userId, paperId);
        if (p.getExtractionStatus() == null) extractInto(p);
        if ("SUCCESS".equals(p.getExtractionStatus()) || "SUCCESS_OCR".equals(p.getExtractionStatus())) {
            papers.save(p);
            return paperText(userId, paperId);
        }
        if (p.getData() == null || p.getData().length > MAX_OCR_FILE) {
            p.setExtractionMessage("AI OCR Read supports files up to 5 MB. This paper is larger, "
                    + "so OCR was not attempted. The paper is still saved and downloadable.");
            papers.save(p);
            return paperText(userId, paperId);
        }
        if (!ocrLimiter.tryAcquire(userId)) {
            p.setExtractionMessage("Daily AI OCR limit reached (5 papers per user per day) to protect "
                    + "AI usage limits. Please try again tomorrow. The paper is still saved and downloadable.");
            papers.save(p);
            return paperText(userId, paperId);
        }
        if (!ai.isConfigured()) {
            p.setExtractionMessage("This paper looks scanned. AI OCR Read needs the Gemini AI key "
                    + "(AI_API_KEY + AI_BASE_URL) configured on the server; it is not available right now. "
                    + "The paper is still saved and downloadable.");
            papers.save(p);
            return paperText(userId, paperId);
        }
        var ocr = ai.ocrDocument(p.getData(), p.getContentType());
        if (!ocr.hasText()) {
            p.setExtractionMessage("AI OCR could not read this paper (" + ocr.diagnostic() + "). "
                    + "The paper is still saved and downloadable. Please try again later.");
            papers.save(p);
            return paperText(userId, paperId);
        }
        String text = ocr.text();
        p.setExtractedText(text);
        boolean partial = text.length() < 200 || text.contains("[unreadable]");
        p.setExtractionStatus(partial ? "PARTIAL" : "SUCCESS_OCR");
        p.setExtractionMessage(partial
                ? "AI OCR read part of this scanned paper; some text may be missing or marked [unreadable]. Please verify against the original PDF."
                : "AI OCR read this scanned paper. Please verify questions against the original PDF.");
        try {
            p.setExtractedQuestionsJson(json.writeValueAsString(PdfTextExtractor.splitQuestions(text)));
        } catch (Exception e) {
            p.setExtractedQuestionsJson("[]");
        }
        p.setExtractedAt(java.time.Instant.now());
        papers.save(p);
        return paperText(userId, paperId);
    }

    /** Force re-extraction (owner/admin only). */
    @Transactional
    public Dtos.PaperTextDto reextract(Long userId, Long paperId) {
        Student user = auth.requireStudent(userId);
        QuestionPaper p = papers.findById(paperId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Paper not found."));
        if (!p.getUploadedBy().getId().equals(userId) && user.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only the uploader or an admin can re-read this paper.");
        }
        extractInto(p);
        papers.save(p);
        return paperText(userId, paperId);
    }

    private static final Set<String> STOP = Set.of("the", "and", "for", "with", "what", "explain",
            "describe", "discuss", "write", "short", "notes", "question", "answer", "marks", "mark",
            "following", "given", "using", "used", "use", "are", "is", "in", "of", "to", "a", "an",
            "on", "by", "from", "that", "this", "which", "how", "why", "define", "list", "state",
            "part", "section", "unit", "page", "total", "time", "hours", "max", "attempt", "any",
            "all", "two", "three", "four", "five", "each", "their", "its", "it", "as", "at", "or");

    /** Important keyword topics from actual extracted text (frequency, real data). */
    private List<String> topTopics(String text, int limit) { return topTopics(text, limit, 2); }

    private List<String> topTopics(String text, int limit, long minFreq) {
        Map<String, Long> freq = new HashMap<>();
        for (String w : text.toLowerCase().replaceAll("[^a-z0-9 ]", " ").split("\\s+")) {
            if (w.length() >= 4 && !STOP.contains(w) && !w.matches(".*\\d.*")) {
                freq.merge(w, 1L, Long::sum);
            }
        }
        return freq.entrySet().stream()
                .filter(e -> e.getValue() >= minFreq)
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(limit).map(Map.Entry::getKey).toList();
    }

    /**
     * Analysis grounded in real extracted text: important topics, topics/questions
     * repeated across approved papers of the same subject with the years they
     * appeared (computed from stored text — never invented), plus AI summary.
     */
    @Transactional
    public Dtos.PaperAnalysisDto analyzePaper(Long userId, Long paperId) {
        QuestionPaper p = visiblePaper(userId, paperId);
        if (p.getExtractionStatus() == null) {
            extractInto(p);
            papers.save(p);
        }
        String text = p.getExtractedText() == null ? "" : p.getExtractedText();
        List<String> topics = topTopics(text, 10);

        List<QuestionPaperRepository.ExtractedTextView> sameSubject =
                papers.extractedTextsBySubject(QuestionPaper.Status.APPROVED, p.getSubject());
        Map<String, Set<Integer>> topicYears = new HashMap<>();
        Map<String, Long> topicPapers = new HashMap<>();
        int compared = 0;
        for (QuestionPaperRepository.ExtractedTextView other : sameSubject) {
            String t = other.getExtractedText();
            if (t == null || t.isBlank()) continue;
            compared++;
            for (String topic : new HashSet<>(topTopics(t, 25, 1))) {
                topicYears.computeIfAbsent(topic, k -> new TreeSet<>()).add(other.getYear());
                topicPapers.merge(topic, 1L, Long::sum);
            }
        }
        List<Dtos.RepeatedTopicDto> repeated = topicYears.entrySet().stream()
                .filter(e -> topicPapers.getOrDefault(e.getKey(), 0L) >= 2)
                .sorted((a, b) -> Long.compare(topicPapers.get(b.getKey()), topicPapers.get(a.getKey())))
                .limit(10)
                .map(e -> new Dtos.RepeatedTopicDto(e.getKey(),
                        List.copyOf(e.getValue()), topicPapers.get(e.getKey())))
                .toList();

        String facts = "Paper: " + p.getTitle() + " (" + p.getSubject() + ", " + p.getYear()
                + "). Extraction: " + p.getExtractionStatus() + ". Important topics from text: "
                + (topics.isEmpty() ? "none detected" : String.join(", ", topics))
                + ". Papers compared: " + compared + ". Repeated topics across years: "
                + (repeated.isEmpty() ? "not enough extracted papers yet to compare"
                        : repeated.stream().map(r -> r.topic() + " in " + r.years())
                                .collect(Collectors.joining("; ")));
        String excerpt = text.length() > 6000 ? text.substring(0, 6000) : text;
        String prompt = "Analyse this real question paper for a student. Use ONLY the facts and "
                + "extracted text below. Never invent questions, years or statistics. "
                + "Give: important topics, what to revise first, exam tips. Simple English.\n\n"
                + facts + "\n\nExtracted text:\n" + excerpt;
        Optional<String> aiText = text.isBlank() ? Optional.empty() : ai.generate(prompt);
        String summary = aiText.orElse("📊 Paper analysis (from real extracted data)\n" + facts
                + (text.isBlank()
                        ? "\n\nNo text could be extracted from this paper, so AI analysis is not possible. "
                                + p.getExtractionMessage()
                        : "\n\nRevise the important topics first"
                                + (repeated.isEmpty() ? "."
                                        : ", especially topics repeated across years.")));
        return new Dtos.PaperAnalysisDto(p.getId(), p.getSubject(), topics, repeated,
                compared, summary, aiText.isPresent());
    }

    /** Explain a selected extracted question, short or long, with follow-up support. */
    public Dtos.AiExamPrepResponse explainQuestion(Long userId, Dtos.ExplainQuestionRequest req) {
        auth.requireStudent(userId);
        boolean longAnswer = "long".equalsIgnoreCase(req.style() == null ? "" : req.style());
        StringBuilder prompt = new StringBuilder("Explain this exam question and its answer in ")
                .append(longAnswer
                        ? "detailed long-answer format (introduction, main points with headings, conclusion), "
                        : "short-answer format (about 5-8 lines), ")
                .append("very simple English, step by step:\n").append(req.question().trim());
        if (req.followUp() != null && !req.followUp().isBlank()) {
            prompt.append("\n\nStudent follow-up question: ").append(req.followUp().trim())
                    .append("\nAnswer the follow-up too.");
        }
        return ai.generate(prompt.toString())
                .map(t -> new Dtos.AiExamPrepResponse(t, true))
                .orElseGet(() -> new Dtos.AiExamPrepResponse(
                        "AI is not configured yet, so I cannot explain this question. "
                                + "Tip: find what the question asks, recall the definition/formula, "
                                + "then write points step by step"
                                + (longAnswer ? " with headings and a conclusion." : " in 5-8 lines."), false));
    }

    /** Generate practice questions from a paper's actual extracted text. */
    @Transactional
    public Dtos.AiExamPrepResponse generatePractice(Long userId, Dtos.GeneratePracticeRequest req) {
        auth.requireStudent(userId);
        String format = req.format() == null ? "MCQ" : req.format().trim().toUpperCase();
        if (!Set.of("MCQ", "2-MARK", "5-MARK", "10-MARK", "13-MARK", "15-MARK", "MIXED").contains(format)) {
            throw new ApiExceptions.BadRequest("Format must be MCQ, 2-mark, 5-mark, 10-mark, 13-mark, 15-mark or mixed.");
        }
        int count = req.count() == null ? 10 : Math.max(1, Math.min(30, req.count()));
        String difficulty = req.difficulty() == null ? "medium" : req.difficulty().trim().toLowerCase();
        QuestionPaper p = req.paperId() == null ? null : visiblePaper(userId, req.paperId());
        String subject = p != null ? p.getSubject()
                : (req.subject() == null || req.subject().isBlank() ? null : req.subject().trim());
        if (subject == null) throw new ApiExceptions.BadRequest("Please choose a paper or enter a subject.");
        String text = p == null || p.getExtractedText() == null ? "" : p.getExtractedText();
        String excerpt = text.length() > 7000 ? text.substring(0, 7000) : text;
        String prompt = "Generate " + count + " " + difficulty + " practice questions in " + format
                + " format for subject " + subject
                + (excerpt.isBlank() ? "."
                        : ", based ONLY on topics in this real extracted question paper text:\n" + excerpt)
                + "\nNumber the questions. After all questions, give 'Answers & explanations' separately. "
                + "Simple English.";
        Optional<String> aiText = ai.generate(prompt);
        // Gemini sometimes returns a truncated fragment (e.g. "1") for garbled
        // extracted text. Never show that: retry once without the excerpt.
        if (aiText.isEmpty() || aiText.get().trim().length() < 80) {
            String retryPrompt = "Generate " + count + " " + difficulty + " practice questions in "
                    + format + " format for subject " + subject
                    + ". Number the questions. After all questions, give "
                    + "'Answers & explanations' separately. Simple English.";
            Optional<String> retry = ai.generate(retryPrompt);
            if (retry.isPresent() && retry.get().trim().length() >= 80) {
                return new Dtos.AiExamPrepResponse(retry.get(), true);
            }
            if (aiText.isPresent() && aiText.get().trim().length() >= 80) {
                return new Dtos.AiExamPrepResponse(aiText.get(), true);
            }
        } else {
            return new Dtos.AiExamPrepResponse(aiText.get(), true);
        }
        // Honest fallback: reuse real extracted questions from the paper.
        List<String> qs = p == null ? List.of() : extractedQuestions(p);
        if (!qs.isEmpty()) {
            StringBuilder sb = new StringBuilder("AI is not configured. Practice with the real "
                    + "questions extracted from this paper (" + format + " style):\n");
            qs.stream().limit(count).forEach(q -> sb.append("\n• ").append(q));
            return new Dtos.AiExamPrepResponse(sb.toString(), false);
        }
        return new Dtos.AiExamPrepResponse(
                "AI is not configured and this paper has no extracted questions yet. "
                        + "Upload a text-based PDF or enable the AI key.", false);
    }

    /** Weak topics + revision plan from the student's real quiz history. */
    @Transactional(readOnly = true)
    public Dtos.AiExamPrepResponse weakTopicsPlan(Long userId) {
        auth.requireStudent(userId);
        List<QuizAttempt> history = attempts.findTop20ByUserIdOrderByCreatedAtDesc(userId);
        if (history.isEmpty()) {
            return new Dtos.AiExamPrepResponse(
                    "No mock-test history yet. Take a mock test in the Mock Test tab first — "
                            + "then I can find your weak subjects and make a revision plan.", false);
        }
        Map<String, double[]> bySubject = new HashMap<>();
        for (QuizAttempt a : history) {
            String subj = a.getSubject() == null || a.getSubject().isBlank() ? "General" : a.getSubject();
            double[] agg = bySubject.computeIfAbsent(subj, k -> new double[2]);
            agg[0] += a.getPercent();
            agg[1] += 1;
        }
        List<Map.Entry<String, Double>> ranked = bySubject.entrySet().stream()
                .map(e -> Map.entry(e.getKey(), Math.round(e.getValue()[0] / e.getValue()[1] * 10) / 10.0))
                .sorted(Map.Entry.comparingByValue()).toList();
        String facts = ranked.stream()
                .map(e -> e.getKey() + ": average " + e.getValue() + "%")
                .collect(Collectors.joining(", "));
        String prompt = "Student mock-test averages by subject (real data): " + facts
                + ". Identify weak subjects (lowest averages), and give a simple 7-day revision "
                + "plan, weakest first. Simple English.";
        return ai.generate(prompt)
                .map(t -> new Dtos.AiExamPrepResponse(t + "\n\n📊 Data used: " + facts, true))
                .orElseGet(() -> {
                    StringBuilder sb = new StringBuilder("📊 Your mock-test averages: " + facts
                            + "\n\nWeakest first — 7-day revision plan:\n");
                    int day = 1;
                    for (Map.Entry<String, Double> e : ranked) {
                        sb.append("Day ").append(day++).append(": Revise ").append(e.getKey())
                                .append(" (").append(e.getValue()).append("%) + 10 practice questions\n");
                        if (day > 7) break;
                    }
                    sb.append("Last day: full mock test + revise mistakes.");
                    return new Dtos.AiExamPrepResponse(sb.toString(), false);
                });
    }

    /* ---------------- Helpers ---------------- */

    private Student requireAdmin(Long userId) {
        Student user = auth.requireStudent(userId);
        if (user.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Only an admin can moderate uploads.");
        }
        return user;
    }

    private String normLevel(String level) {
        String v = level == null ? "" : level.trim().toUpperCase();
        if (!v.equals("SCHOOL") && !v.equals("COLLEGE")) {
            throw new ApiExceptions.BadRequest("Academic level must be SCHOOL or COLLEGE.");
        }
        return v;
    }

    private String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private Dtos.PaperDto toDto(QuestionPaper p) {
        return toDto(p, Set.of(), null);
    }

    private Dtos.PaperDto toDto(QuestionPaperRepository.PaperSummary p, Set<Long> bookmarked,
                                java.time.Instant lastViewedAt) {
        return new Dtos.PaperDto(p.getId(), p.getTitle(), p.getAcademicLevel(), p.getInstitution(),
                p.getDepartment(), p.getClassLevel(), p.getCourse(), p.getSemester(), p.getSubject(),
                p.getSubjectCode(), p.getExamType(), p.getYear(), p.getFileName(), p.getContentType(),
                p.getSizeBytes(), p.getUploadedByName(), p.getUploadedById(),
                p.isVerified(), p.getStatus().name(), p.getDownloadCount(), p.getViewCount(),
                p.getCreatedAt(), p.getExtractionStatus(), p.getPageEstimate(),
                bookmarked.contains(p.getId()), lastViewedAt,
                p.getBoard(), p.getSourceUrl(), p.getRegulation());
    }

    private Dtos.PaperDto toDto(QuestionPaper p, Set<Long> bookmarked, java.time.Instant lastViewedAt) {
        return new Dtos.PaperDto(p.getId(), p.getTitle(), p.getAcademicLevel(), p.getInstitution(),
                p.getDepartment(), p.getClassLevel(), p.getCourse(), p.getSemester(), p.getSubject(),
                p.getSubjectCode(), p.getExamType(), p.getYear(), p.getFileName(), p.getContentType(),
                p.getSizeBytes(), p.getUploadedBy().getName(), p.getUploadedBy().getId(),
                p.isVerified(), p.getStatus().name(), p.getDownloadCount(), p.getViewCount(),
                p.getCreatedAt(), p.getExtractionStatus(), p.getPageEstimate(),
                bookmarked.contains(p.getId()), lastViewedAt,
                p.getBoard(), p.getSourceUrl(), p.getRegulation());
    }

    private Dtos.BankQuestionDto toDto(BankQuestion b) {
        List<String> options = List.of();
        if (b.getOptionsJson() != null) {
            try {
                options = json.readValue(b.getOptionsJson(), new TypeReference<List<String>>() {
                });
            } catch (Exception ignored) {
                options = List.of();
            }
        }
        return new Dtos.BankQuestionDto(b.getId(), b.getSubject(), b.getTopic(), b.getAcademicLevel(),
                b.getClassLevel(), b.getSemester(), b.getDifficulty(), b.getType(), b.getQuestionText(),
                options, b.getCorrectAnswer(), b.getExplanation(), b.getYear(),
                b.getCreatedBy().getName(), b.getCreatedBy().getId(), b.isVerified(),
                b.getStatus().name(), b.getCreatedAt());
    }
}
