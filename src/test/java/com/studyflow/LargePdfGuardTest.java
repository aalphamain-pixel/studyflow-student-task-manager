package com.studyflow;

import com.studyflow.service.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LargePdfGuardTest {

    @Test
    void pdfOver6MbSkipsExtractionWithHonestMessage() {
        byte[] big = new byte[PdfTextExtractor.MAX_EXTRACT_BYTES + 1];
        byte[] head = "%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(head, 0, big, 0, head.length);
        PdfTextExtractor.Result r = PdfTextExtractor.extract(big);
        assertEquals(PdfTextExtractor.SKIPPED_TOO_LARGE, r.status());
        assertEquals("", r.text());
        assertTrue(r.message().contains("still saved and downloadable"));
        assertTrue(r.message().contains("5 MB"));
    }

    @Test
    void smallPdfStillProcessed() {
        PdfTextExtractor.Result r = PdfTextExtractor.extract(
                "%PDF-1.7 tiny".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(PdfTextExtractor.FAILED, r.status());
    }
}
