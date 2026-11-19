package com.offerdesk.module.user.resume.support;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;

/**
 * 简历文件文本提取：PDF 用 PDFBox，DOCX 用 POI，TXT/MD 按 UTF-8（必要时 GB18030）读取。
 */
@Service
public class ResumeFileTextExtractor {

    private static final Charset GB18030 = Charset.forName("GB18030");
    private static final int MAX_PDF_PAGES = 50;
    private static final int MAX_TEXT_CHARS = 200_000;
    private static final int MAX_DOCX_ENTRIES = 2_000;
    private static final long MAX_DOCX_UNCOMPRESSED_BYTES = 50L * 1024 * 1024;

    public String extract(byte[] bytes, String extension) throws IOException {
        return switch (extension) {
            case "pdf" -> extractPdf(bytes);
            case "docx" -> extractDocx(bytes);
            case "txt", "md" -> decodeText(bytes);
            default -> throw new IOException("不支持的文件类型");
        };
    }

    private String extractPdf(byte[] bytes) throws IOException {
        try (PDDocument document = PDDocument.load(bytes)) {
            if (document.getNumberOfPages() > MAX_PDF_PAGES) {
                throw new IOException("PDF 页数超过上限");
            }
            return checkTextLength(new PDFTextStripper().getText(document));
        }
    }

    private String extractDocx(byte[] bytes) throws IOException {
        validateDocxZip(bytes);
        StringBuilder text = new StringBuilder();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (XWPFParagraph paragraph : document.getParagraphs()) {
                text.append(paragraph.getText()).append('\n');
            }
            for (XWPFTable table : document.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        text.append(cell.getText()).append(' ');
                    }
                    text.append('\n');
                }
            }
        }
        return checkTextLength(text.toString());
    }

    /**
     * DOCX 是 ZIP：先做条目数/解压总量预检，避免高压缩比文件在 POI 解析时耗尽 CPU/内存。
     * 只读到上限即停止，不会把整个压缩包展开到内存。
     */
    private void validateDocxZip(byte[] bytes) throws IOException {
        int entries = 0;
        long total = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_DOCX_ENTRIES) {
                    throw new IOException("DOCX 内部条目过多");
                }
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    total += read;
                    if (total > MAX_DOCX_UNCOMPRESSED_BYTES) {
                        throw new IOException("DOCX 解压后体积超过上限");
                    }
                }
            }
        }
    }

    private String checkTextLength(String text) throws IOException {
        if (text.length() > MAX_TEXT_CHARS) {
            throw new IOException("文件文本内容超过上限");
        }
        return text;
    }

    /** 中文简历常见 GBK 编码，UTF-8 出现替换符时回退 GB18030。 */
    private String decodeText(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') >= 0) {
            return new String(bytes, GB18030);
        }
        return text;
    }
}
