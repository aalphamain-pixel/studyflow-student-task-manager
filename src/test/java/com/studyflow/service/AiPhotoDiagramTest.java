package com.studyflow.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AiPhotoDiagramTest {
    @Test void diagramRequestDetected() {
        assertNotNull(AiService.diagramInstruction("Explain photosynthesis with a diagram"));
        assertNotNull(AiService.diagramInstruction("Water cycle picture la explain pannunga"));
        assertNotNull(AiService.diagramInstruction("ஒளிச்சேர்க்கை படம் வரைந்து விளக்கு"));
        assertTrue(AiService.diagramInstruction("Explain with a flowchart")
                .contains("text diagram"));
    }
    @Test void normalQuestionNoDiagram() {
        assertNull(AiService.diagramInstruction("What is photosynthesis?"));
        assertNull(AiService.diagramInstruction(""));
        assertNull(AiService.diagramInstruction(null));
    }
    @Test void supportedImageMagicBytes() {
        byte[] png = new byte[16];
        png[0] = (byte) 0x89; png[1] = 'P'; png[2] = 'N'; png[3] = 'G';
        assertTrue(AiService.isSupportedImage(png, "image/png"));
        assertFalse(AiService.isSupportedImage(png, "image/jpeg"));

        byte[] jpg = new byte[16];
        jpg[0] = (byte) 0xFF; jpg[1] = (byte) 0xD8; jpg[2] = (byte) 0xFF;
        assertTrue(AiService.isSupportedImage(jpg, "image/jpeg"));

        byte[] webp = new byte[16];
        System.arraycopy("RIFF".getBytes(), 0, webp, 0, 4);
        System.arraycopy("WEBP".getBytes(), 0, webp, 8, 4);
        assertTrue(AiService.isSupportedImage(webp, "image/webp"));

        assertFalse(AiService.isSupportedImage("not an image at all".getBytes(), "image/png"));
        assertFalse(AiService.isSupportedImage(png, "application/pdf"));
        assertFalse(AiService.isSupportedImage(null, "image/png"));
    }
}
