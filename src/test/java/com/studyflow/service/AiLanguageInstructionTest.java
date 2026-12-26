package com.studyflow.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AiLanguageInstructionTest {
    @Test void englishQuestionEnglishAnswer() {
        assertTrue(AiService.languageInstruction("What is photosynthesis?")
                .contains("simple English"));
    }
    @Test void tanglishQuestionTanglishAnswer() {
        assertTrue(AiService.languageInstruction("Photosynthesis na enna, epdi work aagum sollunga")
                .contains("TANGLISH"));
    }
    @Test void tamilScriptQuestionTamilAnswer() {
        assertTrue(AiService.languageInstruction("ஒளிச்சேர்க்கை என்றால் என்ன?")
                .contains("TAMIL script"));
    }
    @Test void explicitTamilOverridesEnglishQuestion() {
        assertTrue(AiService.languageInstruction("What is gravity? Answer in Tamil")
                .contains("TAMIL script"));
    }
    @Test void explicitTanglishOverrides() {
        assertTrue(AiService.languageInstruction("Explain loops in Tanglish")
                .contains("TANGLISH"));
    }
    @Test void explicitEnglishOverridesTanglish() {
        assertTrue(AiService.languageInstruction("Loop na enna, answer in English")
                .contains("simple English only"));
    }
}
