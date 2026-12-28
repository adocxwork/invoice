package com.invoicecheck.extraction;

import com.invoicecheck.config.AppProperties;
import java.io.IOException;
import java.util.Arrays;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/** Checks an upload is a type we can read, and pulls the stored text out of digital PDFs. */
@Component
public class DocumentReader {

    /** A page with less text than this is treated as a picture of a page. */
    private static final int MIN_TEXT_PER_PAGE = 30;

    private final int maxPages;

    public DocumentReader(AppProperties properties) {
        this.maxPages = properties.maxPages();
    }

    /** @param textLayer null when any page is a scan or photo */
    public record Document(String contentType, String textLayer) {
    }

    /** @throws IllegalArgumentException with a message for the clerk when the file cannot be used */
    public Document read(byte[] content) {
        // Look at the first bytes, because a file's name and declared type can both be wrong.
        if (startsWith(content, 0x25, 0x50, 0x44, 0x46)) {
            return new Document("application/pdf", pdfText(content));
        }
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
            return new Document("image/jpeg", null);
        }
        if (startsWith(content, 0x89, 0x50, 0x4E, 0x47)) {
            return new Document("image/png", null);
        }
        throw new IllegalArgumentException("is not a PDF, JPEG or PNG");
    }

    private String pdfText(byte[] content) {
        try (var pdf = Loader.loadPDF(content)) {
            int pages = pdf.getNumberOfPages();
            if (pages == 0 || pages > maxPages) {
                throw new IllegalArgumentException("has " + pages + " pages. The limit is " + maxPages);
            }
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            var all = new StringBuilder();
            boolean everyPageHasText = true;
            for (int page = 1; page <= pages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                var text = stripper.getText(pdf).replace("\u0000", "");
                everyPageHasText &= text.strip().length() >= MIN_TEXT_PER_PAGE;
                all.append(text).append('\n');
            }
            return everyPageHasText ? all.toString() : null;
        } catch (InvalidPasswordException e) {
            throw new IllegalArgumentException("is password protected. Ask the supplier for an unlocked copy", e);
        } catch (IOException e) {
            throw new IllegalArgumentException("is damaged and cannot be opened", e);
        }
    }

    private static boolean startsWith(byte[] content, int... signature) {
        return content.length > signature.length && Arrays.equals(signature,
                IntStream.range(0, signature.length).map(i -> content[i] & 0xFF).toArray());
    }
}
