package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.CollectorService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Automatic Paper Collector — admin only (enforced in CollectorService).
 * Discover official candidates, stage/verify, approve import or reject.
 */
@RestController
@RequestMapping("/api/admin/collector")
public class CollectorController {

    private final CollectorService collector;

    public CollectorController(CollectorService collector) {
        this.collector = collector;
    }

    @PostMapping("/discover")
    public List<CollectorService.SourceProbe> discover(
            @RequestBody(required = false) Dtos.CollectorDiscoverRequest request) {
        return collector.discover(JwtAuthFilter.currentStudentId(),
                request == null ? null : request.board());
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        return collector.dashboard(JwtAuthFilter.currentStudentId());
    }

    @GetMapping("/staged")
    public Map<String, Object> staged(@RequestParam(required = false) String board,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) Integer classLevel,
                                      @RequestParam(required = false) Integer year,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        List<Dtos.StagedPaperDto> all = collector.list(JwtAuthFilter.currentStudentId(),
                        board, status, q, classLevel, year).stream()
                .map(Dtos.StagedPaperDto::from).toList();
        int safeSize = Math.max(1, Math.min(size, 100));
        int from = Math.min(page * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        return Map.of("papers", all.subList(from, to), "total", all.size(),
                "page", page, "size", safeSize,
                "totalPages", (int) Math.ceil((double) all.size() / safeSize));
    }

    @PostMapping("/staged/{id}/download")
    public Dtos.StagedPaperDto download(@PathVariable Long id) {
        return Dtos.StagedPaperDto.from(collector.stageDownload(JwtAuthFilter.currentStudentId(), id));
    }

    @PostMapping("/staged/batch-download")
    public List<Dtos.StagedPaperDto> batchDownload(@RequestBody Dtos.CollectorBatchRequest request) {
        return request.ids().stream()
                .map(id -> Dtos.StagedPaperDto.from(
                        collector.stageDownload(JwtAuthFilter.currentStudentId(), id)))
                .toList();
    }

    /** Manual staging into the review queue (admin only). */
    @PostMapping(value = "/stage-manual", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Dtos.StagedPaperDto stageManual(@RequestPart("file") MultipartFile file,
                                           @RequestParam(required = false) String board,
                                           @RequestParam String subject,
                                           @RequestParam(required = false) String subjectCode,
                                           @RequestParam(required = false) Integer classLevel,
                                           @RequestParam(required = false) Integer year,
                                           @RequestParam(required = false) String sourceUrl) throws IOException {
        return Dtos.StagedPaperDto.from(collector.stageManual(JwtAuthFilter.currentStudentId(),
                file.getBytes(), file.getOriginalFilename(), board, subject, subjectCode,
                classLevel, year, sourceUrl));
    }

    @PostMapping("/staged/{id}/approve")
    public Dtos.StagedPaperDto approve(@PathVariable Long id) {
        return Dtos.StagedPaperDto.from(collector.approve(JwtAuthFilter.currentStudentId(), id));
    }

    @PostMapping("/staged/batch-approve")
    public List<Dtos.StagedPaperDto> batchApprove(@RequestBody Dtos.CollectorBatchRequest request) {
        return request.ids().stream()
                .map(id -> Dtos.StagedPaperDto.from(
                        collector.approve(JwtAuthFilter.currentStudentId(), id)))
                .toList();
    }

    @PostMapping("/staged/{id}/reject")
    public Dtos.StagedPaperDto reject(@PathVariable Long id) {
        return Dtos.StagedPaperDto.from(collector.reject(JwtAuthFilter.currentStudentId(), id));
    }

    @PostMapping("/staged/{id}/review")
    public Dtos.StagedPaperDto review(@PathVariable Long id) {
        return Dtos.StagedPaperDto.from(collector.markReview(JwtAuthFilter.currentStudentId(), id));
    }

    @GetMapping("/staged/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        byte[] data = collector.stagedPdf(JwtAuthFilter.currentStudentId(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=staged-" + id + ".pdf")
                .header("X-Content-Type-Options", "nosniff")
                .body(data);
    }
}
