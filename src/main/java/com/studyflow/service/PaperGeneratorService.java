package com.studyflow.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.BankQuestion;
import com.studyflow.model.GeneratedPaper;
import com.studyflow.model.QuestionPaper;
import com.studyflow.model.Student;
import com.studyflow.repository.BankQuestionRepository;
import com.studyflow.repository.GeneratedPaperRepository;
import com.studyflow.repository.QuestionPaperRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Section 1 — AI Question Paper Generator.
 * Real AI (Gemini via AiService) when a key is configured; otherwise an honest
 * rule-based fallback built from real Question Bank questions and extracted
 * previous-year paper questions, labelled by source. Repeated-topic analysis
 * is computed only from papers actually stored in the database — never invented.
 */
@Service
public class PaperGeneratorService {

    private static final Set<String> LEVELS = Set.of("SCHOOL", "COLLEGE");
    private static final Set<String> DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD", "MIXED");
    private static final Set<String> TYPES = Set.of("MCQ", "2", "5", "10", "13", "15", "MIXED");
    private static final Set<String> LENGTHS = Set.of("SHORT", "MEDIUM", "FULL");
    private static final Set<String> STOP = Set.of("what", "explain", "discuss", "describe", "write",
            "short", "notes", "note", "with", "from", "that", "this", "define", "give", "list",
            "state", "difference", "between", "example", "examples", "using", "used", "uses",
            "the", "and", "for", "are", "how", "why", "when", "which", "following", "question",
            "answer", "marks", "mark", "part", "section", "university", "examination", "exam");

    private final AiService ai;
    private final AuthService auth;
    private final BankQuestionRepository bankQuestions;
    private final QuestionPaperRepository papers;
    private final GeneratedPaperRepository generated;
    private final ObjectMapper json;

    public PaperGeneratorService(AiService ai, AuthService auth,
                                 BankQuestionRepository bankQuestions,
                                 QuestionPaperRepository papers,
                                 GeneratedPaperRepository generated,
                                 ObjectMapper json) {
        this.ai = ai;
        this.auth = auth;
        this.bankQuestions = bankQuestions;
        this.papers = papers;
        this.generated = generated;
        this.json = json;
    }

    /* ================= Generate ================= */

    @Transactional(readOnly = true)
    public Dtos.GeneratedPaperDto generate(Long userId, Dtos.GeneratePaperRequest req) {
        auth.requireStudent(userId);
        String level = norm(req.level(), "COLLEGE", LEVELS, "level");
        String difficulty = norm(req.difficulty(), "MEDIUM", DIFFICULTIES, "difficulty");
        String type = norm(req.type(), "MIXED", TYPES, "question type");
        String length = norm(req.length(), "MEDIUM", LENGTHS, "paper length");
        int count = req.count() == null ? defaultCount(length) : req.count();
        if (count < 1 || count > 50) throw new ApiExceptions.BadRequest("Question count must be between 1 and 50.");
        if (req.marksPerQuestion() != null && (req.marksPerQuestion() < 1 || req.marksPerQuestion() > 100))
            throw new ApiExceptions.BadRequest("Marks per question must be between 1 and 100.");
        if (req.totalMarks() != null && (req.totalMarks() < count || req.totalMarks() > 1000))
            throw new ApiExceptions.BadRequest("Total marks must be at least the question count and at most 1000.");
        if (req.semester() != null && (req.semester() < 1 || req.semester() > 12))
            throw new ApiExceptions.BadRequest("Semester must be between 1 and 12.");
        if (req.classLevel() != null && (req.classLevel() < 6 || req.classLevel() > 12))
            throw new ApiExceptions.BadRequest("Class must be between 6 and 12.");
        String subject = req.subject().trim();
        String topic = req.topic() == null ? "" : req.topic().trim();

        List<QuestionPaperRepository.ExtractedTextView> subjectPapers = approvedPapers(subject);
        List<Dtos.RepeatedTopicDto> repeated = repeatedTopics(subjectPapers);

        Optional<List<Dtos.GeneratedQuestion>> aiQuestions = aiGenerate(req, level, difficulty,
                type, length, count, subject, topic, repeated, subjectPapers.size());
        boolean aiPowered = aiQuestions.isPresent();
        List<Dtos.GeneratedQuestion> questions = aiQuestions
                .orElseGet(() -> fallback(req, difficulty, type, count, subject, topic, subjectPapers, repeated));
        questions = applyMarks(questions, req, type);

        String sourceNote = aiPowered
                ? "Generated by AI for " + subject + ". Repeated-topic data below comes only from "
                  + subjectPapers.size() + " previous-year paper(s) stored in StudyFlow."
                : "AI key not available, so this paper was built from real Question Bank and "
                  + "previous-year paper questions stored in StudyFlow ("
                  + subjectPapers.size() + " paper(s) analysed for this subject), "
                  + "plus clearly-labelled practice prompts where the bank had too few questions.";
        if (subjectPapers.isEmpty())
            sourceNote += " No previous-year papers for this subject are stored yet, so no repeated-question statistics are shown.";

        String title = subject + (topic.isBlank() ? "" : " — " + topic) + " Practice Paper";
        int total = questions.stream().mapToInt(Dtos.GeneratedQuestion::marks).sum();
        return new Dtos.GeneratedPaperDto(null, title, subject, level, difficulty, length,
                total, questions, aiPowered, sourceNote, repeated, subjectPapers.size(), null);
    }

    private Optional<List<Dtos.GeneratedQuestion>> aiGenerate(Dtos.GeneratePaperRequest req, String level,
            String difficulty, String type, String length, int count, String subject, String topic,
            List<Dtos.RepeatedTopicDto> repeated, int papersAnalyzed) {
        String prompt = "Create a " + length.toLowerCase() + " exam question paper as a JSON array ONLY "
                + "(no markdown, no extra text). Each item: {\"text\":string,\"options\":[4 strings] or [],"
                + "\"type\":\"MCQ|2|5|10|13|15\",\"difficulty\":\"EASY|MEDIUM|HARD\",\"topic\":string,"
                + "\"answer\":string,\"explanation\":string}. Exactly " + count + " questions. "
                + "Level: " + level + (req.classLevel() != null ? " class " + req.classLevel() : "")
                + (req.semester() != null ? " semester " + req.semester() : "")
                + ". Subject: " + subject + (topic.isBlank() ? "" : ". Topic: " + topic)
                + ". Difficulty: " + difficulty + ". Question type: " + type
                + " (MCQ needs 4 options; numbered types are mark-based written questions). "
                + "Simple English. Answers and explanations separate from questions. "
                + (repeated.isEmpty()
                    ? "No previous-year data is available; do not claim any question is repeated."
                    : "Topics actually repeated in " + papersAnalyzed + " stored previous-year papers: "
                      + repeated.stream().map(r -> r.topic() + " " + r.years()).collect(Collectors.joining(", "))
                      + ". Prefer these topics; do not invent other statistics.");
        return ai.generate(prompt).flatMap(text -> parseAiQuestions(text, count, difficulty, type));
    }

    private Optional<List<Dtos.GeneratedQuestion>> parseAiQuestions(String text, int count,
                                                                     String difficulty, String type) {
        try {
            int start = text.indexOf('[');
            int end = text.lastIndexOf(']');
            if (start < 0 || end <= start) return Optional.empty();
            JsonNode arr = json.readTree(text.substring(start, end + 1));
            if (!arr.isArray() || arr.isEmpty()) return Optional.empty();
            List<Dtos.GeneratedQuestion> out = new ArrayList<>();
            for (JsonNode n : arr) {
                String qText = n.path("text").asText("").trim();
                if (qText.isBlank()) continue;
                List<String> options = new ArrayList<>();
                n.path("options").forEach(o -> options.add(o.asText()));
                String qType = normQuiet(n.path("type").asText(type), TYPES, type);
                out.add(new Dtos.GeneratedQuestion(qText, options, defaultMarks(qType), qType,
                        normQuiet(n.path("difficulty").asText(difficulty), DIFFICULTIES, difficulty),
                        n.path("topic").asText(""), n.path("answer").asText(""),
                        n.path("explanation").asText(""), "AI generated"));
                if (out.size() >= count) break;
            }
            return out.isEmpty() ? Optional.empty() : Optional.of(out);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private List<Dtos.GeneratedQuestion> fallback(Dtos.GeneratePaperRequest req, String difficulty,
            String type, int count, String subject, String topic,
            List<QuestionPaperRepository.ExtractedTextView> subjectPapers, List<Dtos.RepeatedTopicDto> repeated) {
        Set<String> repeatedWords = repeated.stream().map(Dtos.RepeatedTopicDto::topic)
                .collect(Collectors.toSet());
        List<Dtos.GeneratedQuestion> pool = new ArrayList<>();

        for (BankQuestion b : bankQuestions.search(BankQuestion.Status.APPROVED, null, null,
                subject, topic.isBlank() ? null : topic, null, null, null, null, null)) {
            pool.add(new Dtos.GeneratedQuestion(b.getQuestionText(), parseOptions(b.getOptionsJson()),
                    defaultMarks(bankType(b)), bankType(b), b.getDifficulty(),
                    b.getTopic() == null ? "" : b.getTopic(),
                    b.getCorrectAnswer() == null ? "" : b.getCorrectAnswer(),
                    b.getExplanation() == null ? "" : b.getExplanation(),
                    "Question Bank" + (b.getYear() != null ? " (" + b.getYear() + ")" : "")));
        }
        for (QuestionPaperRepository.ExtractedTextView p : subjectPapers) {
            for (String q : extractedQuestions(p)) {
                if (!topic.isBlank() && !q.toLowerCase().contains(topic.toLowerCase())) continue;
                pool.add(new Dtos.GeneratedQuestion(q, List.of(), 5, "5", difficulty, subject,
                        "Answer not stored with this previous-year paper. Write your answer, then check with your notes or the AI Assistant.",
                        "Taken from the actual " + p.getYear() + " paper stored in StudyFlow.",
                        "Previous-year paper " + p.getYear()));
            }
        }
        // Most relevant first: repeated-topic questions, then requested difficulty/type.
        pool.sort(Comparator
                .comparingInt((Dtos.GeneratedQuestion q) -> relevance(q, repeatedWords, difficulty, type))
                .reversed());
        List<Dtos.GeneratedQuestion> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Dtos.GeneratedQuestion q : pool) {
            if (out.size() >= count) break;
            if (seen.add(q.text().toLowerCase())) out.add(q);
        }
        // Clearly-labelled practice prompts only if the real bank is too small.
        String focus = topic.isBlank() ? subject : topic;
        String[] templates = {
                "Explain " + focus + " in simple words with one example.",
                "Write short notes on " + focus + ".",
                "Discuss the important points of " + focus + " with a neat explanation.",
                "What are the advantages and limitations related to " + focus + "?",
                "Explain the working/concept of " + focus + " step by step.",
                "Compare the key ideas in " + focus + " and give examples.",
                "Describe " + focus + " in detail with a suitable diagram description.",
                "Why is " + focus + " important in " + subject + "? Explain."};
        int i = 0;
        while (out.size() < count) {
            String t = templates[i % templates.length];
            if (i >= templates.length) t = t + " (Practice set " + (i / templates.length + 1) + ")";
            String qType = type.equals("MIXED") ? mixedType(out.size()) : type;
            out.add(new Dtos.GeneratedQuestion(t, qType.equals("MCQ")
                    ? List.of("Option A", "Option B", "Option C", "Option D") : List.of(),
                    defaultMarks(qType), qType, difficulty.equals("MIXED") ? "MEDIUM" : difficulty,
                    focus, "Prepare the answer from your class notes, then verify with the AI Assistant.",
                    "Practice prompt generated because the Question Bank has fewer than " + count
                            + " questions for this subject yet.",
                    "StudyFlow practice prompt"));
            i++;
        }
        return out;
    }

    private int relevance(Dtos.GeneratedQuestion q, Set<String> repeatedWords,
                          String difficulty, String type) {
        int score = 0;
        String lower = q.text().toLowerCase();
        for (String w : repeatedWords) if (lower.contains(w)) score += 10;
        if (!difficulty.equals("MIXED") && difficulty.equalsIgnoreCase(q.difficulty())) score += 3;
        if (!type.equals("MIXED") && type.equals(q.type())) score += 3;
        if (q.source().startsWith("Previous-year")) score += 2;
        return score;
    }

    /* ================= Reduce ================= */

    @Transactional(readOnly = true)
    public Dtos.GeneratedPaperDto reduce(Long userId, Dtos.ReducePaperRequest req) {
        auth.requireStudent(userId);
        if (req.questions() == null || req.questions().isEmpty())
            throw new ApiExceptions.BadRequest("No questions to reduce.");
        int keep = req.keepCount() == null ? Math.max(1, req.questions().size() / 2) : req.keepCount();
        if (keep < 1 || keep > req.questions().size())
            throw new ApiExceptions.BadRequest("Keep count must be between 1 and " + req.questions().size() + ".");
        String subject = req.subject() == null ? "" : req.subject().trim();
        List<QuestionPaperRepository.ExtractedTextView> subjectPapers = subject.isBlank() ? List.of() : approvedPapers(subject);
        List<Dtos.RepeatedTopicDto> repeated = repeatedTopics(subjectPapers);
        Set<String> repeatedWords = repeated.stream().map(Dtos.RepeatedTopicDto::topic)
                .collect(Collectors.toSet());

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < req.questions().size(); i++) order.add(i);
        order.sort(Comparator.comparingInt((Integer idx) -> {
            Dtos.GeneratedQuestion q = req.questions().get(idx);
            int score = relevance(q, repeatedWords, "MIXED", "MIXED") + q.marks();
            if ("HARD".equalsIgnoreCase(q.difficulty())) score += 2;
            return score;
        }).reversed());
        Set<Integer> keepIdx = new HashSet<>(order.subList(0, keep));
        List<Dtos.GeneratedQuestion> out = new ArrayList<>();
        for (int i = 0; i < req.questions().size(); i++)
            if (keepIdx.contains(i)) out.add(req.questions().get(i));
        int total = out.stream().mapToInt(Dtos.GeneratedQuestion::marks).sum();
        String note = "Reduced to the " + keep + " most important questions (repeated topics from "
                + subjectPapers.size() + " stored previous-year paper(s), marks and difficulty).";
        return new Dtos.GeneratedPaperDto(null, subject + " — Most Important Questions", subject,
                null, null, "SHORT", total, out, false, note, repeated, subjectPapers.size(), null);
    }

    /* ================= Save / list / delete (own only) ================= */

    @Transactional
    public Dtos.GeneratedPaperDto save(Long userId, Dtos.SaveGeneratedPaperRequest req) {
        Student user = auth.requireStudent(userId);
        List<Dtos.GeneratedQuestion> questions = validQuestions(req.questions());
        GeneratedPaper gp = new GeneratedPaper();
        gp.setOwner(user);
        gp.setTitle(req.title() == null || req.title().isBlank()
                ? req.subject().trim() + " Practice Paper" : req.title().trim());
        gp.setSubject(req.subject().trim());
        gp.setConfigJson(req.configJson());
        gp.setContentJson(writeJson(questions));
        generated.save(gp);
        return toDto(gp, questions);
    }

    @Transactional(readOnly = true)
    public List<Dtos.SavedPaperDto> listSaved(Long userId) {
        auth.requireStudent(userId);
        return generated.findByOwnerIdOrderByCreatedAtDesc(userId).stream()
                .map(gp -> {
                    List<Dtos.GeneratedQuestion> qs = readQuestions(gp.getContentJson());
                    return new Dtos.SavedPaperDto(gp.getId(), gp.getTitle(), gp.getSubject(),
                            qs.size(), qs.stream().mapToInt(Dtos.GeneratedQuestion::marks).sum(),
                            gp.getCreatedAt());
                }).toList();
    }

    @Transactional(readOnly = true)
    public Dtos.GeneratedPaperDto getSaved(Long userId, Long id) {
        auth.requireStudent(userId);
        GeneratedPaper gp = generated.findByIdAndOwnerId(id, userId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Saved paper not found."));
        return toDto(gp, readQuestions(gp.getContentJson()));
    }

    @Transactional
    public void deleteSaved(Long userId, Long id) {
        auth.requireStudent(userId);
        GeneratedPaper gp = generated.findByIdAndOwnerId(id, userId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Saved paper not found."));
        generated.delete(gp);
    }

    private Dtos.GeneratedPaperDto toDto(GeneratedPaper gp, List<Dtos.GeneratedQuestion> questions) {
        return new Dtos.GeneratedPaperDto(gp.getId(), gp.getTitle(), gp.getSubject(), null, null, null,
                questions.stream().mapToInt(Dtos.GeneratedQuestion::marks).sum(), questions, false,
                "Saved generated paper.", List.of(), 0, gp.getCreatedAt());
    }

    /* ================= PDF download (pure Java) ================= */

    public byte[] pdf(String title, String subject, List<Dtos.GeneratedQuestion> questions,
                      boolean includeAnswers) {
        List<Dtos.GeneratedQuestion> qs = validQuestions(questions);
        List<String> lines = new ArrayList<>();
        lines.add(title == null || title.isBlank() ? "Question Paper" : title.trim());
        if (subject != null && !subject.isBlank()) lines.add("Subject: " + subject.trim());
        lines.add("Total marks: " + qs.stream().mapToInt(Dtos.GeneratedQuestion::marks).sum()
                + "   Questions: " + qs.size());
        lines.add("");
        for (int i = 0; i < qs.size(); i++) {
            Dtos.GeneratedQuestion q = qs.get(i);
            lines.addAll(wrap("Q" + (i + 1) + ". " + q.text() + "  [" + q.marks() + " marks]"));
            if (q.options() != null) {
                char letter = 'A';
                for (String opt : q.options()) lines.add("    " + (letter++) + ") " + opt);
            }
            lines.add("");
        }
        if (includeAnswers) {
            lines.add("ANSWER KEY & EXPLANATIONS");
            lines.add("");
            for (int i = 0; i < qs.size(); i++) {
                Dtos.GeneratedQuestion q = qs.get(i);
                if (q.answer() != null && !q.answer().isBlank())
                    lines.addAll(wrap("Q" + (i + 1) + " answer: " + q.answer()));
                if (q.explanation() != null && !q.explanation().isBlank())
                    lines.addAll(wrap("Explanation: " + q.explanation()));
                lines.add("");
            }
        }
        lines.add("Generated with StudyFlow");
        return simplePdf(lines);
    }

    /** Minimal multi-page text PDF (Helvetica), no external library. */
    static byte[] simplePdf(List<String> lines) {
        int perPage = 45;
        List<List<String>> pages = new ArrayList<>();
        for (int i = 0; i < lines.size(); i += perPage)
            pages.add(lines.subList(i, Math.min(lines.size(), i + perPage)));
        if (pages.isEmpty()) pages.add(List.of(""));

        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        int pageCount = pages.size();
        int fontId = 3 + pageCount * 2;
        // 1 catalog, 2 pages, then per page: page obj + content obj, last font
        offsets.add(pdf.length());
        pdf.append("1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) kids.append(3 + i * 2).append(" 0 R ");
        offsets.add(pdf.length());
        pdf.append("2 0 obj<</Type/Pages/Kids[").append(kids).append("]/Count ")
                .append(pageCount).append(">>endobj\n");
        for (int i = 0; i < pageCount; i++) {
            int pageId = 3 + i * 2, contentId = pageId + 1;
            offsets.add(pdf.length());
            pdf.append(pageId).append(" 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]")
                    .append("/Contents ").append(contentId).append(" 0 R/Resources<</Font<</F1 ")
                    .append(fontId).append(" 0 R>>>>>>endobj\n");
            StringBuilder content = new StringBuilder("BT /F1 12 Tf 50 800 Td 16 TL ");
            for (String line : pages.get(i))
                content.append("(").append(escapePdf(line)).append(") Tj T* ");
            content.append("ET");
            byte[] bytes = content.toString().getBytes(StandardCharsets.ISO_8859_1);
            offsets.add(pdf.length());
            pdf.append(contentId).append(" 0 obj<</Length ").append(bytes.length)
                    .append(">>stream\n").append(content).append("\nendstream endobj\n");
        }
        offsets.add(pdf.length());
        pdf.append(fontId).append(" 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n");
        int xref = pdf.length();
        int total = fontId + 1;
        pdf.append("xref\n0 ").append(total).append("\n0000000000 65535 f \n");
        for (int off : offsets) pdf.append(String.format("%010d 00000 n \n", off));
        pdf.append("trailer<</Size ").append(total).append("/Root 1 0 R>>\nstartxref\n")
                .append(xref).append("\n%%EOF");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(pdf.toString().getBytes(StandardCharsets.ISO_8859_1));
        return out.toByteArray();
    }

    private static String escapePdf(String s) {
        String clean = s == null ? "" : s.replaceAll("[^\\x20-\\x7E]", " ");
        return clean.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }

    private static List<String> wrap(String text) {
        List<String> out = new ArrayList<>();
        String t = text == null ? "" : text.trim();
        while (t.length() > 92) {
            int cut = t.lastIndexOf(' ', 92);
            if (cut < 40) cut = 92;
            out.add(t.substring(0, cut).trim());
            t = "   " + t.substring(cut).trim();
        }
        out.add(t);
        return out;
    }

    /* ================= helpers ================= */

    private List<QuestionPaperRepository.ExtractedTextView> approvedPapers(String subject) {
        return papers.extractedTextsBySubject(QuestionPaper.Status.APPROVED, subject);
    }

    /** Repeated topics computed only from stored extracted paper text, with real years. */
    private List<Dtos.RepeatedTopicDto> repeatedTopics(List<QuestionPaperRepository.ExtractedTextView> subjectPapers) {
        Map<String, Set<Integer>> yearsByWord = new HashMap<>();
        Map<String, Set<Long>> papersByWord = new HashMap<>();
        for (QuestionPaperRepository.ExtractedTextView p : subjectPapers) {
            if (p.getExtractedText() == null || p.getExtractedText().isBlank()) continue;
            Set<String> words = new HashSet<>();
            for (String w : p.getExtractedText().toLowerCase().split("[^a-z]+"))
                if (w.length() >= 5 && !STOP.contains(w)) words.add(w);
            for (String w : words) {
                yearsByWord.computeIfAbsent(w, k -> new TreeSet<>()).add(p.getYear());
                papersByWord.computeIfAbsent(w, k -> new HashSet<>()).add(p.getId());
            }
        }
        return yearsByWord.entrySet().stream()
                .filter(e -> papersByWord.get(e.getKey()).size() >= 2)
                .sorted(Comparator.comparingInt(
                        (Map.Entry<String, Set<Integer>> e) -> papersByWord.get(e.getKey()).size()).reversed())
                .limit(10)
                .map(e -> new Dtos.RepeatedTopicDto(e.getKey(), List.copyOf(e.getValue()),
                        papersByWord.get(e.getKey()).size()))
                .toList();
    }

    private List<String> extractedQuestions(QuestionPaperRepository.ExtractedTextView p) {
        if (p.getExtractedQuestionsJson() == null || p.getExtractedQuestionsJson().isBlank())
            return List.of();
        try {
            return json.readValue(p.getExtractedQuestionsJson(), new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<String> parseOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) return List.of();
        try {
            return json.readValue(optionsJson, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<Dtos.GeneratedQuestion> applyMarks(List<Dtos.GeneratedQuestion> questions,
                                                    Dtos.GeneratePaperRequest req, String type) {
        int n = questions.size();
        List<Dtos.GeneratedQuestion> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Dtos.GeneratedQuestion q = questions.get(i);
            int marks;
            if (req.marksPerQuestion() != null) marks = req.marksPerQuestion();
            else if (req.totalMarks() != null) {
                int base = req.totalMarks() / n;
                marks = i == n - 1 ? req.totalMarks() - base * (n - 1) : base;
            } else marks = q.marks() > 0 ? q.marks() : defaultMarks(q.type());
            out.add(new Dtos.GeneratedQuestion(q.text(), q.options() == null ? List.of() : q.options(),
                    marks, q.type(), q.difficulty(), q.topic(), q.answer(), q.explanation(), q.source()));
        }
        return out;
    }

    private List<Dtos.GeneratedQuestion> validQuestions(List<Dtos.GeneratedQuestion> questions) {
        if (questions == null || questions.isEmpty())
            throw new ApiExceptions.BadRequest("Paper has no questions.");
        if (questions.size() > 100)
            throw new ApiExceptions.BadRequest("Paper can have at most 100 questions.");
        for (Dtos.GeneratedQuestion q : questions)
            if (q.text() == null || q.text().isBlank())
                throw new ApiExceptions.BadRequest("Every question needs text.");
        return questions;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new ApiExceptions.BadRequest("Could not save this paper.");
        }
    }

    private List<Dtos.GeneratedQuestion> readQuestions(String contentJson) {
        try {
            return json.readValue(contentJson, new TypeReference<List<Dtos.GeneratedQuestion>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private static int defaultCount(String length) {
        return switch (length) {
            case "SHORT" -> 5;
            case "FULL" -> 20;
            default -> 10;
        };
    }

    private static int defaultMarks(String type) {
        return switch (type == null ? "5" : type) {
            case "MCQ" -> 1;
            case "2" -> 2;
            case "10" -> 10;
            case "13" -> 13;
            case "15" -> 15;
            default -> 5;
        };
    }

    private static String mixedType(int index) {
        return List.of("MCQ", "2", "5", "10", "13", "15").get(index % 6);
    }

    private static String bankType(BankQuestion b) {
        String t = b.getType() == null ? "" : b.getType().toUpperCase();
        if (t.contains("MCQ")) return "MCQ";
        if (t.contains("SHORT")) return "2";
        if (t.contains("LONG")) return "10";
        return TYPES.contains(t) ? t : "5";
    }

    private static String norm(String value, String fallback, Set<String> allowed, String label) {
        if (value == null || value.isBlank()) return fallback;
        String v = value.trim().toUpperCase();
        if (!allowed.contains(v)) throw new ApiExceptions.BadRequest("Invalid " + label + ": " + value);
        return v;
    }

    private static String normQuiet(String value, Set<String> allowed, String fallback) {
        if (value == null) return fallback;
        String v = value.trim().toUpperCase();
        return allowed.contains(v) ? v : fallback;
    }
}
