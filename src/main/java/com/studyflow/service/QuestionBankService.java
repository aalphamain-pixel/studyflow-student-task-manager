package com.studyflow.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.BankQuestion;
import com.studyflow.model.QuestionPaper;
import com.studyflow.model.QuizAttempt;
import com.studyflow.model.Student;
import com.studyflow.repository.BankQuestionRepository;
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
 * Papers/questions: teacher+admin uploads are verified & approved instantly;
 * student contributions stay PENDING until an admin approves them.
 * Files live as BLOBs in the database, so they survive restarts/redeploys.
 */
@Service
public class QuestionBankService {

    private static final long MAX_FILE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/webp");
    private static final Set<String> EXAM_TYPES = Set.of(
            "TERM", "MIDTERM", "ANNUAL", "MODEL", "INTERNAL", "UNIVERSITY", "OTHER");

    private final QuestionPaperRepository papers;
    private final BankQuestionRepository questions;
    private final QuizAttemptRepository attempts;
    private final AuthService auth;
    private final AiService ai;
    private final ObjectMapper json;

    public QuestionBankService(QuestionPaperRepository papers, BankQuestionRepository questions,
                               QuizAttemptRepository attempts, AuthService auth,
                               AiService ai, ObjectMapper json) {
        this.papers = papers;
        this.questions = questions;
        this.attempts = attempts;
        this.auth = auth;
        this.ai = ai;
        this.json = json;
    }

    /* ---------------- Papers ---------------- */

    @Transactional
    public Dtos.PaperDto uploadPaper(Long userId, MultipartFile file, String title,
                                     String academicLevel, String institution, String department,
                                     Integer classLevel, String course, Integer semester,
                                     String subject, String subjectCode, String examType, Integer year) {
        Student user = auth.requireStudent(userId);
        if (file == null || file.isEmpty()) throw new ApiExceptions.BadRequest("Please choose a PDF or image file.");
        if (file.getSize() > MAX_FILE) throw new ApiExceptions.BadRequest("File is too large. Please upload under 5 MB.");
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_TYPES.contains(type)) {
            throw new ApiExceptions.BadRequest("Only PDF, PNG, JPG or WebP files are allowed.");
        }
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
        p.setFileName(file.getOriginalFilename() == null ? "paper.pdf" : file.getOriginalFilename());
        p.setContentType(type);
        p.setSizeBytes(file.getSize());
        try {
            p.setData(file.getBytes());
        } catch (IOException e) {
            throw new ApiExceptions.BadRequest("Could not read the uploaded file. Please try again.");
        }
        p.setUploadedBy(user);
        boolean trusted = user.getRole() == Student.Role.TEACHER || user.getRole() == Student.Role.ADMIN;
        p.setVerified(trusted);
        p.setStatus(trusted ? QuestionPaper.Status.APPROVED : QuestionPaper.Status.PENDING);
        return toDto(papers.save(p));
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperDto> searchPapers(Long userId, String q, String level, Integer classLevel,
                                            String department, Integer semester, String examType,
                                            Integer year, String subject, String sort) {
        auth.requireStudent(userId);
        List<QuestionPaper> found = papers.search(QuestionPaper.Status.APPROVED,
                blankToNull(q), level == null ? null : normLevel(level), classLevel,
                blankToNull(department), semester,
                examType == null ? null : examType.trim().toUpperCase(), year, blankToNull(subject));
        Comparator<QuestionPaper> cmp = "popular".equalsIgnoreCase(sort)
                ? Comparator.comparingLong((QuestionPaper p) -> p.getDownloadCount() + p.getViewCount()).reversed()
                : Comparator.comparing(QuestionPaper::getCreatedAt).reversed();
        return found.stream().sorted(cmp).limit(200).map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<Dtos.PaperDto> myPapers(Long userId) {
        auth.requireStudent(userId);
        return papers.findByUploadedByIdOrderByCreatedAtDesc(userId).stream().map(this::toDto).toList();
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
        papers.delete(p);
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
        out.put("papers", papers.findByStatusOrderByCreatedAtDesc(QuestionPaper.Status.PENDING)
                .stream().map(this::toDto).toList());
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
                null, null, null, req.subject().trim()).size();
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
        return new Dtos.PaperDto(p.getId(), p.getTitle(), p.getAcademicLevel(), p.getInstitution(),
                p.getDepartment(), p.getClassLevel(), p.getCourse(), p.getSemester(), p.getSubject(),
                p.getSubjectCode(), p.getExamType(), p.getYear(), p.getFileName(), p.getContentType(),
                p.getSizeBytes(), p.getUploadedBy().getName(), p.getUploadedBy().getId(),
                p.isVerified(), p.getStatus().name(), p.getDownloadCount(), p.getViewCount(),
                p.getCreatedAt());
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
