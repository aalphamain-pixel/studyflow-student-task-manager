package com.studyflow.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AiLengthInstructionTest {
    @Test void shortMeansShort() {
        String r = AiService.lengthInstruction("Explain photosynthesis shortly");
        assertNotNull(r); assertTrue(r.contains("SHORT")); assertTrue(r.contains("5-6"));
    }
    @Test void tenLinesExact() {
        String r = AiService.lengthInstruction("Give only 10 lines about gravity");
        assertNotNull(r); assertTrue(r.contains("EXACTLY 10 lines")); assertTrue(r.contains("No introduction"));
    }
    @Test void wordNumberLines() {
        String r = AiService.lengthInstruction("Explain in ten points");
        assertNotNull(r); assertTrue(r.contains("EXACTLY 10 points"));
    }
    @Test void oneLine() {
        assertTrue(AiService.lengthInstruction("Answer in one line").contains("EXACTLY 1 line"));
    }
    @Test void noInstructionUsesDetailedDefault() {
        assertNull(AiService.lengthInstruction("What is photosynthesis?"));
    }
}
