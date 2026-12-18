package de.answer.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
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
import java.util.ArrayList;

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
        var paths = new ArrayList<String>();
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
        if (!Files.exists(inPdfPath)) {
            log.error("Missing input: {}", inPdfPath);
            return;
        }
        try (PDDocument document = Loader.loadPDF(inPdfPath.toFile())) {
            if (document.getNumberOfPages() == 0) {
                return;
            }
            interleave(document);
            save(document, output, force);
        }
    }

    private static void interleave(PDDocument document) {
        var pages = new ArrayList<PDPage>(document.getNumberOfPages());
        for (PDPage page : document.getPages()) {
            // Preserve inherited attributes before changing the page's parent.
            page.setResources(page.getResources());
            page.setMediaBox(page.getMediaBox());
            page.setCropBox(page.getCropBox());
            page.setRotation(page.getRotation());
            pages.add(page);
        }

        int middle = (pages.size() + 1) / 2;
        PDPageTree ordered = new PDPageTree();
        for (int i = 0; i < middle; i++) {
            ordered.add(pages.get(i));
            if (middle + i < pages.size()) {
                ordered.add(pages.get(middle + i));
            }
        }
        document.getDocumentCatalog().getCOSObject().setItem(COSName.PAGES, ordered);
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
