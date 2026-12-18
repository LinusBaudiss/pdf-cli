package de.answer.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class PdfCliApplicationTest {

    @TempDir
    Path directory;

    @Test
    void forceCannotOverwriteInput() throws IOException {
        createPdf("input.pdf", 4);
        assertThatIOException().isThrownBy(() ->
                new PdfCliApplication(directory).run("input.pdf", "input.pdf", "--force"));
        assertPages("input.pdf", 1, 2, 3, 4);
    }

    @Test
    void forceReplacesExistingOutput() throws IOException {
        createPdf("scan.pdf", 4);
        Files.writeString(directory.resolve("result.pdf"), "old");
        new PdfCliApplication(directory).run("--force", "scan.pdf", "result.pdf");
        assertPages("result.pdf", 1, 3, 2, 4);
    }

    @Test
    void rejectsExtraArgumentsBeforeReadingDefaults() throws IOException {
        createPdf("input.pdf", 4);
        org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
                .isThrownBy(() -> new PdfCliApplication(directory).run("a", "b", "c"))
                .withMessageContaining("Usage");
        assertThat(directory.resolve("output.pdf")).doesNotExist();
    }

    @Test
    void interleavesAllFiftyPairs() throws IOException {
        createPdf("scan.pdf", 100);
        new PdfCliApplication(directory).run("scan.pdf", "result.pdf");

        int[] expected = new int[100];
        for (int i = 0; i < 50; i++) {
            expected[2 * i] = i + 1;
            expected[2 * i + 1] = i + 51;
        }
        assertPages("result.pdf", expected);
    }

    @Test
    void leavesUnrelatedFilesInWorkingDirectoryUntouched() throws IOException {
        createPdf("input.pdf", 4);
        Path unrelated = Files.writeString(directory.resolve("shuffled_to_split.pdf"), "original");
        new PdfCliApplication(directory).run();
        assertThat(unrelated).hasContent("original");
        assertPages("output.pdf", 1, 3, 2, 4);
    }

    @Test
    void interleavesThreePages() throws IOException {
        createPdf("input.pdf", 3);
        new PdfCliApplication(directory).run();
        assertPages("output.pdf", 1, 3, 2);
    }

    @Test
    void keepsTwoPages() throws IOException {
        createPdf("input.pdf", 2);
        new PdfCliApplication(directory).run();
        assertPages("output.pdf", 1, 2);
    }

    @Test
    void keepsSinglePage() throws IOException {
        createPdf("input.pdf", 1);
        new PdfCliApplication(directory).run();
        assertPages("output.pdf", 1);
    }

    @Test
    void interleavesOddPages() throws IOException {
        createPdf("input.pdf", 5);
        new PdfCliApplication(directory).run();
        assertPages("output.pdf", 1, 4, 2, 5, 3);
    }

    @Test
    void protectsInputWhenUsedAsOutput() throws IOException {
        createPdf("input.pdf", 4);
        assertThatIOException().isThrownBy(() ->
                new PdfCliApplication(directory).run("input.pdf", "input.pdf"));
        assertPages("input.pdf", 1, 2, 3, 4);
    }

    @Test
    void mainRunsWithoutSpring() throws Exception {
        assertThat(getClass().getClassLoader().getResource("org/springframework/boot/SpringApplication.class"))
                .isNull();
        createPdf("source.pdf", 4);
        PdfCliApplication.main(new String[] {directory.resolve("source.pdf").toString(),
                directory.resolve("result.pdf").toString()});
        assertPages("result.pdf", 1, 3, 2, 4);
    }

    @Test
    void interleavesBothHalvesUsingDefaultNames() throws IOException {
        createPdf("input.pdf", 6);

        new PdfCliApplication(directory).run();

        assertPages("output.pdf", 1, 4, 2, 5, 3, 6);
        assertPages("input.pdf", 1, 2, 3, 4, 5, 6);
        assertThat(directory.resolve("shuffled_to_split.pdf")).doesNotExist();
    }

    @Test
    void singleArgumentUsesDefaultOutput() throws IOException {
        createPdf("scan.pdf", 4);

        new PdfCliApplication(directory).run("scan.pdf");

        assertPages("output.pdf", 1, 3, 2, 4);
    }

    @Test
    void preservesExistingOutputAtExplicitPath() throws IOException {
        createPdf("source.pdf", 4);
        Path output = Files.writeString(directory.resolve("result.pdf"), "old");

        assertThatIOException().isThrownBy(() ->
                new PdfCliApplication(directory).run("source.pdf", output.toString()))
                .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
        assertThat(output).hasContent("old");
        assertThat(directory.resolve("output.pdf")).doesNotExist();
    }

    @Test
    void missingInputCreatesNoFiles() throws IOException {
        new PdfCliApplication(directory).run("missing.pdf");

        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void propagatesInvalidPdfError() throws IOException {
        Files.writeString(directory.resolve("input.pdf"), "invalid");

        assertThatIOException().isThrownBy(() -> new PdfCliApplication(directory).run());
        assertThat(directory.resolve("output.pdf")).doesNotExist();
    }

    @Test
    void bookmarkStillPointsToMovedPage() throws IOException {
        createPdf("input.pdf", 4);
        new PdfCliApplication(directory).run();
        try (PDDocument result = Loader.loadPDF(directory.resolve("output.pdf").toFile())) {
            var outline = result.getDocumentCatalog().getDocumentOutline();
            assertThat(outline).isNotNull();
            assertThat(outline.getFirstChild().findDestinationPage(result)).isEqualTo(result.getPage(1));
        }
    }

    // Encode the original page number in its width so it survives reordering.
    private void createPdf(String name, int count) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int i = 1; i <= count; i++) {
                document.addPage(new PDPage(new PDRectangle(500 + i, 700)));
            }
            if (count == 4) {
                var outline = new PDDocumentOutline();
                var item = new PDOutlineItem();
                item.setTitle("Third page");
                item.setDestination(document.getPage(2));
                outline.addLast(item);
                document.getDocumentCatalog().setDocumentOutline(outline);
            }
            document.save(directory.resolve(name).toFile());
        }
    }

    private void assertPages(String name, int... expected) throws IOException {
        assertThat(directory.resolve(name)).exists();
        try (PDDocument document = Loader.loadPDF(directory.resolve(name).toFile())) {
            assertThat(document.getNumberOfPages()).isEqualTo(expected.length);
            for (int i = 0; i < expected.length; i++) {
                assertThat(document.getPage(i).getMediaBox().getWidth())
                        .as("width of page %d in %s", i + 1, name)
                        .isEqualTo(500 + expected[i]);
            }
        }
    }
}
