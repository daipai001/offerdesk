package com.offerdesk.module.user.resume.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ResumeFileTextExtractorTest {

    private final ResumeFileTextExtractor extractor = new ResumeFileTextExtractor();

    @Test
    void rejectsPdfWithTooManyPages() throws Exception {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int page = 0; page < 51; page++) {
                document.addPage(new PDPage());
            }
            document.save(output);
            pdf = output.toByteArray();
        }

        assertThrows(IOException.class, () -> extractor.extract(pdf, "pdf"));
    }
}
