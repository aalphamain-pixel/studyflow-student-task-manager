package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.PaperGeneratorService;
import com.studyflow.service.QuestionBankService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/** Question Bank & Previous Year Papers — all roles; moderation is admin-only. */
@RestController
@RequestMapping("/api/question-bank")
public class QuestionBankController {

    private final QuestionBankService bank;
    private final PaperGeneratorService generator;

    public QuestionBankController(QuestionBankService bank, PaperGeneratorService generator) {
        this.bank = bank;
        this.generator = generator;
    }

    private Long me() {
        return JwtAuthFilter.currentStudentId();
    }

    /* Papers */
    @GetMapping("/papers")
    public Dtos.PaperPageDto papers(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) String level,
                                      @RequestParam(required = false) Integer classLevel,
                                      @RequestParam(required = false) String department,
                                      @RequestParam(required = false) Integer semester,
                                      @RequestParam(required = false) String examType,
                                      @RequestParam(required = false) Integer year,
                                      @RequestParam(required = false) String subject,
                                      @RequestParam(required = false) String sort,
                                      @RequestParam(required = false) Boolean bookmarkedOnly,
                                      @RequestParam(required = false) String board,
                                      @RequestParam(required = false) Integer page,
                                      @RequestParam(required = false) Integer size,
                                      @RequestParam(required = false) String subjectCode,
                                      @RequestParam(required = false) String session,
                                      @RequestParam(required = false) String regulation) {
        return bank.searchPapers(me(), q, level, classLevel, department, semester,
                examType, year, subject, sort, bookmarkedOnly, board, page, size, subjectCode, session, regulation);
    }

    @PostMapping(value = "/papers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Dtos.PaperDto> uploadPaper(
            @RequestParam MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam String academicLevel,
            @RequestParam(required = false) String institution,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Integer classLevel,
            @RequestParam(required = false) String course,
            @RequestParam(required = false) Integer semester,
            @RequestParam String subject,
            @RequestParam(required = false) String subjectCode,
            @RequestParam(required = false) String examType,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String board,
            @RequestParam(required = false) String sourceUrl,
            @RequestParam(required = false) String regulation) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bank.uploadPaper(me(), file, title,
                academicLevel, institution, department, classLevel, course, semester,
                subject, subjectCode, examType, year, board, sourceUrl, regulation));
    }

    /* Bookmarks & recently viewed (Section 2) — own-only */
    @PostMapping("/papers/{id}/bookmark")
    public Dtos.BookmarkToggleDto toggleBookmark(@PathVariable Long id) {
        return bank.toggleBookmark(me(), id);
    }

    @GetMapping("/papers/bookmarks")
    public List<Dtos.PaperDto> myBookmarks() {
        return bank.myBookmarks(me());
    }

    @GetMapping("/papers/recent")
    public List<Dtos.PaperDto> recentlyViewed() {
        return bank.recentlyViewed(me());
    }

    @GetMapping("/papers/mine")
    public List<Dtos.PaperDto> myPapers() {
        return bank.myPapers(me());
    }

    @GetMapping("/papers/{id}/view")
    public ResponseEntity<byte[]> viewPaper(@PathVariable Long id) {
        return fileResponse(bank.paperFile(me(), id, false), false);
    }

    @GetMapping("/papers/{id}/download")
    public ResponseEntity<byte[]> downloadPaper(@PathVariable Long id) {
        return fileResponse(bank.paperFile(me(), id, true), true);
    }

    @PostMapping("/papers/{id}/report")
    public ResponseEntity<Dtos.PaperReportDto> reportPaper(@PathVariable Long id,
            @Valid @RequestBody Dtos.ReportPaperRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bank.reportPaper(me(), id, request.reason()));
    }

    @GetMapping("/admin/reports")
    public List<Dtos.PaperReportDto> paperReports() {
        return bank.paperReports(me());
    }

    @PutMapping("/admin/reports/{id}/resolve")
    public Dtos.PaperReportDto resolveReport(@PathVariable Long id) {
        return bank.resolveReport(me(), id);
    }

    @DeleteMapping("/papers/{id}")
    public ResponseEntity<Void> deletePaper(@PathVariable Long id) {
        bank.deletePaper(me(), id);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<byte[]> fileResponse(QuestionBankService.PaperFile f, boolean download) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download ? "attachment" : "inline") + "; filename=\"" + f.fileName() + "\"")
                .body(f.data());
    }

    /* AI PDF Reader */
    @GetMapping("/papers/{id}/text")
    public Dtos.PaperTextDto paperText(@PathVariable Long id) {
        return bank.paperText(me(), id);
    }

    @PostMapping("/papers/{id}/extract")
    public Dtos.PaperTextDto reextract(@PathVariable Long id) {
        return bank.reextract(me(), id);
    }

    @PostMapping("/papers/{id}/ocr")
    public Dtos.PaperTextDto ocr(@PathVariable Long id) {
        return bank.ocrRead(me(), id);
    }

    @GetMapping("/papers/{id}/analysis")
    public Dtos.PaperAnalysisDto analyzePaper(@PathVariable Long id) {
        return bank.analyzePaper(me(), id);
    }

    @PostMapping("/ai/explain-question")
    public Dtos.AiExamPrepResponse explainQuestion(
            @Valid @RequestBody Dtos.ExplainQuestionRequest request) {
        return bank.explainQuestion(me(), request);
    }

    @PostMapping("/ai/generate-practice")
    public Dtos.AiExamPrepResponse generatePractice(
            @Valid @RequestBody Dtos.GeneratePracticeRequest request) {
        return bank.generatePractice(me(), request);
    }

    @GetMapping("/ai/weak-topics")
    public Dtos.AiExamPrepResponse weakTopics() {
        return bank.weakTopicsPlan(me());
    }

    /* Practice questions */
    @GetMapping("/questions")
    public List<Dtos.BankQuestionDto> questions(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) String level,
                                                @RequestParam(required = false) String subject,
                                                @RequestParam(required = false) String topic,
                                                @RequestParam(required = false) String difficulty,
                                                @RequestParam(required = false) String type,
                                                @RequestParam(required = false) Integer year,
                                                @RequestParam(required = false) Integer classLevel,
                                                @RequestParam(required = false) Integer semester) {
        return bank.searchQuestions(me(), q, level, subject, topic, difficulty, type,
                year, classLevel, semester);
    }

    @PostMapping("/questions")
    public ResponseEntity<Dtos.BankQuestionDto> addQuestion(
            @Valid @RequestBody Dtos.BankQuestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bank.addQuestion(me(), request));
    }

    @GetMapping("/questions/mine")
    public List<Dtos.BankQuestionDto> myQuestions() {
        return bank.myQuestions(me());
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable Long id) {
        bank.deleteQuestion(me(), id);
        return ResponseEntity.noContent().build();
    }

    /* Quiz */
    @PostMapping("/quiz/start")
    public List<Dtos.BankQuestionDto> startQuiz(@RequestBody Dtos.QuizStartRequest request) {
        return bank.startQuiz(me(), request);
    }

    @PostMapping("/quiz/submit")
    public Dtos.QuizResultDto submitQuiz(@RequestBody Dtos.QuizSubmitRequest request) {
        return bank.submitQuiz(me(), request);
    }

    @GetMapping("/quiz/history")
    public List<Dtos.QuizAttemptDto> quizHistory() {
        return bank.quizHistory(me());
    }

    /* Admin moderation */
    @GetMapping("/admin/pending")
    public Map<String, Object> pending() {
        return bank.pendingForAdmin(me());
    }

    @PutMapping("/admin/papers/{id}")
    public Dtos.PaperDto moderatePaper(@PathVariable Long id,
                                       @Valid @RequestBody Dtos.ModerationRequest request) {
        return bank.moderatePaper(me(), id, request.action());
    }

    @GetMapping("/admin/papers/{id}/metadata")
    public Dtos.PaperDto adminGetPaper(@PathVariable Long id) {
        return bank.adminGetPaper(me(), id);
    }

    @PutMapping("/admin/papers/{id}/metadata")
    public Dtos.PaperDto adminUpdatePaperMetadata(@PathVariable Long id,
            @Valid @RequestBody Dtos.AdminPaperMetadataRequest request) {
        return bank.adminUpdatePaperMetadata(me(), id, request);
    }

    @PutMapping("/admin/questions/{id}")
    public Dtos.BankQuestionDto moderateQuestion(@PathVariable Long id,
                                                 @Valid @RequestBody Dtos.ModerationRequest request) {
        return bank.moderateQuestion(me(), id, request.action());
    }

    /* AI exam prep */
    @PostMapping("/ai/practice-questions")
    public Dtos.AiExamPrepResponse aiPractice(@Valid @RequestBody Dtos.AiExamPrepRequest request) {
        return bank.aiPracticeQuestions(me(), request);
    }

    @PostMapping("/ai/explain")
    public Dtos.AiExamPrepResponse aiExplain(@Valid @RequestBody Dtos.AiExamPrepRequest request) {
        return bank.aiExplain(me(), request);
    }

    @PostMapping("/ai/repeated-topics")
    public Dtos.AiExamPrepResponse aiRepeated(@Valid @RequestBody Dtos.AiExamPrepRequest request) {
        return bank.aiRepeatedTopics(me(), request);
    }

    @PostMapping("/ai/mock-test")
    public Dtos.AiExamPrepResponse aiMock(@Valid @RequestBody Dtos.AiExamPrepRequest request) {
        return bank.aiMockTest(me(), request);
    }

    /* AI Question Paper Generator (Section 1) */
    @PostMapping("/generator/generate")
    public Dtos.GeneratedPaperDto generatePaper(@Valid @RequestBody Dtos.GeneratePaperRequest request) {
        return generator.generate(me(), request);
    }

    @PostMapping("/generator/reduce")
    public Dtos.GeneratedPaperDto reducePaper(@RequestBody Dtos.ReducePaperRequest request) {
        return generator.reduce(me(), request);
    }

    @PostMapping("/generator/save")
    public ResponseEntity<Dtos.GeneratedPaperDto> saveGenerated(
            @Valid @RequestBody Dtos.SaveGeneratedPaperRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(generator.save(me(), request));
    }

    @GetMapping("/generator/saved")
    public List<Dtos.SavedPaperDto> savedPapers() {
        return generator.listSaved(me());
    }

    @GetMapping("/generator/saved/{id}")
    public Dtos.GeneratedPaperDto savedPaper(@PathVariable Long id) {
        return generator.getSaved(me(), id);
    }

    @DeleteMapping("/generator/saved/{id}")
    public ResponseEntity<Void> deleteSavedPaper(@PathVariable Long id) {
        generator.deleteSaved(me(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/generator/pdf")
    public ResponseEntity<byte[]> generatedPdf(@RequestBody Dtos.PaperPdfRequest request) {
        byte[] pdf = generator.pdf(request.title(), request.subject(), request.questions(),
                Boolean.TRUE.equals(request.includeAnswers()));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"studyflow-question-paper.pdf\"")
                .body(pdf);
    }
}
