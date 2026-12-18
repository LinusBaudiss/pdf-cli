package de.answer.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.Splitter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageTree;
import org.slf4j.Logger;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@SpringBootApplication
public class PdfCliApplication implements CommandLineRunner {

    private static final String INPUT_PDF = "input.pdf";
    private static final String OUTPUT_PDF = "output.pdf";
    private static final String TERMINATING_PROGRAM = "terminating program!";
    private static final Logger log = org.slf4j.LoggerFactory.getLogger(PdfCliApplication.class);

    private final Path workingDirectory;

    public PdfCliApplication() {
        this(Path.of(""));
    }

    PdfCliApplication(Path workingDirectory) {
        this.workingDirectory = workingDirectory;
    }

    public static void main(String[] args) {
        log.info("STARTING THE APPLICATION");
        SpringApplication.run(PdfCliApplication.class, args);
        log.info("APPLICATION FINISHED");
    }

    @Override
    public void run(String... args) throws IOException {
        var paths = new java.util.ArrayList<String>();
        boolean force = false;
        for (String arg : args) {
            if ("--force".equals(arg) && !force) {
                force = true;
            } else if (arg.startsWith("--") || paths.size() == 2) {
                throw new IllegalArgumentException("Usage: pdf-cli [--force] [input.pdf [output.pdf]]");
            } else {
                paths.add(arg);
            }
        }

        String inPdf = paths.isEmpty() ? INPUT_PDF : paths.getFirst();
        String outPdf = paths.size() < 2 ? OUTPUT_PDF : paths.getLast();
        Path inPdfPath = workingDirectory.resolve(inPdf);
        Path output = workingDirectory.resolve(outPdf);
        if (Files.exists(output) && Files.isSameFile(inPdfPath, output)) {
            throw new IOException("Input and output must be different files");
        }
        PDDocument document;
        if (Files.exists(inPdfPath)) {
            log.info("loading in-pdf: {}", inPdf);
            document = Loader.loadPDF(inPdfPath.toFile());
        } else {
            log.info("in-pdf does not exist!");
            log.info(TERMINATING_PROGRAM);
            return;
        }

        int pageCount = document.getNumberOfPages();
        log.info("page-count: {}", pageCount);
        PDPageTree pages = document.getDocumentCatalog().getPages();
        if (pages.getCount() > 0) {
            int pageCountDividedByTwo = pageCount / 2;
            log.info("page-count-divided-by-two: {}", pageCountDividedByTwo);
            int i = 0;
            log.info("shuffling pages...");
            while (i < 2 * pageCountDividedByTwo) {
                int stableIndex = i;
                int moveIndex = stableIndex + pageCount - pageCountDividedByTwo;
                PDPage movePage = pages.get(moveIndex);
                PDPage stablePage = pages.get(stableIndex);
                pages.insertAfter(movePage, stablePage);
                i += 2;
            }
            log.info("done shuffling!");

            //fail check
            int numberOfPagesAfterShuffle = document.getNumberOfPages();
            int expectedNumberOfPagesAfterShuffle = pageCount + pageCountDividedByTwo;
            if (numberOfPagesAfterShuffle != expectedNumberOfPagesAfterShuffle) {
                log.info("number-of-pages-after-shuffle {} not equal expected-number-of-pages-after-shuffle {}!",
                        numberOfPagesAfterShuffle, expectedNumberOfPagesAfterShuffle);
                log.info(TERMINATING_PROGRAM);
                document.close();
                return;
            }

            try (document) {
                Splitter splitter = new Splitter();
                splitter.setStartPage(1);
                splitter.setEndPage(pageCount);
                splitter.setSplitAtPage(pageCount + 1);
                log.info("splitting pdf...");
                List<PDDocument> splitDocuments = splitter.split(document);
                log.info("done splitting!");

                for (PDDocument splitDocument : splitDocuments) {

                    try (splitDocument) {
                        save(splitDocument, output, force);
                    }
                }

            }
        } else {
            log.info("in-pdf has to few pages: {}", pageCount);
            document.close();
            log.info(TERMINATING_PROGRAM);
        }
    }

    private static void save(PDDocument document, Path output, boolean force) throws IOException {
        if (!force) {
            try (var stream = Files.newOutputStream(output, java.nio.file.StandardOpenOption.CREATE_NEW)) {
                document.save(stream);
            }
            return;
        }

        Path staged = Files.createTempFile(output.toAbsolutePath().getParent(), ".pdf-cli-", ".pdf");
        try {
            document.save(staged.toFile());
            Files.move(staged, output, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
