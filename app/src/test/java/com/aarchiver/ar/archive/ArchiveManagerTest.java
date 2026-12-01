package com.aarchiver.ar.archive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ArchiveManagerTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void zipRoundTrip() throws Exception {
        roundTrip(directorySource(), ArchiveFormatDetector.Format.ZIP, null);
    }

    @Test public void sevenZRoundTrip() throws Exception {
        roundTrip(directorySource(), ArchiveFormatDetector.Format.SEVEN_Z, null);
    }

    @Test public void tarRoundTrip() throws Exception {
        roundTrip(directorySource(), ArchiveFormatDetector.Format.TAR, null);
    }

    @Test public void tarGzipRoundTrip() throws Exception {
        roundTrip(directorySource(), ArchiveFormatDetector.Format.TAR_GZ, null);
    }

    @Test public void gzipRoundTrip() throws Exception {
        roundTrip(textSource(), ArchiveFormatDetector.Format.GZIP, null);
    }

    @Test public void bzip2RoundTrip() throws Exception {
        roundTrip(textSource(), ArchiveFormatDetector.Format.BZIP2, null);
    }

    @Test public void xzRoundTrip() throws Exception {
        roundTrip(textSource(), ArchiveFormatDetector.Format.XZ, null);
    }

    private File directorySource() throws Exception {
        File root = temporary.newFolder("source");
        File nested = new File(root, "nested/empty");
        assertTrue(nested.mkdirs());
        File text = new File(root, "nested/message.txt");
        Files.write(text.toPath(), "streaming archive test".getBytes(StandardCharsets.UTF_8));
        return root;
    }

    private File textSource() throws Exception {
        File text = temporary.newFile("message.txt");
        Files.write(text.toPath(), "streaming archive test".getBytes(StandardCharsets.UTF_8));
        return text;
    }

    @Test public void encryptedZipRoundTripAndWrongPassword() throws Exception {
        File source = temporary.newFile("secret.txt");
        Files.write(source.toPath(), "confidential test payload".getBytes(StandardCharsets.UTF_8));
        File archive = new File(temporary.getRoot(), "secret.zip");
        ArchiveManager.Result created = ArchiveManager.create(Collections.singletonList(source), archive,
                ArchiveFormatDetector.Format.ZIP, ArchiveManager.Level.NORMAL,
                "test-password".toCharArray(), null);
        assertEquals(ArchiveManager.Outcome.SUCCESS, created.outcome);

        File extracted = temporary.newFolder("encrypted-extract");
        ArchiveManager.Result result = ArchiveManager.extract(archive, extracted,
                "test-password".toCharArray(), null, null, null);
        assertEquals(ArchiveManager.Outcome.SUCCESS, result.outcome);
        assertTrue(new File(extracted, "secret.txt").isFile());

        ArchiveManager.Result wrong = ArchiveManager.test(archive, "wrong-password".toCharArray(), null);
        assertEquals(ArchiveManager.Outcome.FAILED, wrong.outcome);
    }

    @Test public void rejectsZipSlipAndDoesNotOverwriteConflictsSilently() throws Exception {
        File archive = new File(temporary.getRoot(), "traversal.zip");
        try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("../escaped.txt"));
            output.write("unsafe".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        File destination = temporary.newFolder("safe");
        ArchiveManager.Result traversal = ArchiveManager.extract(archive, destination,
                null, null, null, null);
        assertEquals(ArchiveManager.Outcome.FAILED, traversal.outcome);
        assertFalse(new File(temporary.getRoot(), "escaped.txt").exists());

        File source = temporary.newFile("existing.txt");
        Files.write(source.toPath(), "archive content".getBytes(StandardCharsets.UTF_8));
        File regularZip = new File(temporary.getRoot(), "regular.zip");
        assertEquals(ArchiveManager.Outcome.SUCCESS, ArchiveManager.create(Collections.singletonList(source),
                regularZip, ArchiveFormatDetector.Format.ZIP, ArchiveManager.Level.NORMAL, null, null).outcome);
        File conflictDir = temporary.newFolder("conflict");
        File existing = new File(conflictDir, "existing.txt");
        Files.write(existing.toPath(), "keep this".getBytes(StandardCharsets.UTF_8));
        ArchiveManager.Result conflict = ArchiveManager.extract(regularZip, conflictDir,
                null, null, null, null);
        assertEquals(ArchiveManager.Outcome.FAILED, conflict.outcome);
        assertEquals("keep this", new String(Files.readAllBytes(existing.toPath()), StandardCharsets.UTF_8));
    }

    @Test public void validatesCorruptAndUnsupportedArchives() throws Exception {
        File broken = temporary.newFile("broken.zip");
        Files.write(broken.toPath(), new byte[] {1, 2, 3, 4, 5});
        assertEquals(ArchiveManager.Outcome.FAILED,
                ArchiveValidator.test(broken, null, null).outcome);
        assertFalse(ArchiveFormatDetector.isSupportedArchive(new File("sample.rar")));
    }

    @Test public void streamsLargeFilesWithoutLoadingWholeFile() throws Exception {
        File large = new File(temporary.getRoot(), "large.bin");
        byte[] block = new byte[64 * 1024];
        for (int i = 0; i < block.length; i++) block[i] = (byte) (i * 31);
        try (FileOutputStream output = new FileOutputStream(large)) {
            for (int i = 0; i < 128; i++) output.write(block);
        }
        roundTrip(large, ArchiveFormatDetector.Format.ZIP, null);
    }

    private void roundTrip(File source, ArchiveFormatDetector.Format format, char[] password) throws Exception {
        File archive = new File(temporary.getRoot(), "roundtrip" + format.suffix);
        ArchiveManager.Result created = ArchiveManager.create(List.of(source), archive, format,
                ArchiveManager.Level.NORMAL, password, null);
        assertEquals(format.label + " creation", ArchiveManager.Outcome.SUCCESS, created.outcome);
        assertTrue(archive.isFile() && archive.length() > 0);
        File destination = new File(temporary.getRoot(), "extract-" + format.name());
        assertTrue(destination.mkdirs());
        ArchiveManager.Result extracted = ArchiveManager.extract(archive, destination,
                null, null, null, null);
        assertEquals(format.label + " extraction", ArchiveManager.Outcome.SUCCESS, extracted.outcome);
        assertTrue("archive integrity", ArchiveValidator.test(archive, null, null).outcome
                == ArchiveManager.Outcome.SUCCESS);
        boolean singleStream = format == ArchiveFormatDetector.Format.GZIP
                || format == ArchiveFormatDetector.Format.BZIP2
                || format == ArchiveFormatDetector.Format.XZ;
        File restored = new File(destination, singleStream ? "roundtrip" : source.getName());
        if (source.isFile()) {
            assertTrue(restored.isFile());
            assertEquals(source.length(), restored.length());
        } else {
            assertTrue(new File(restored, "nested/message.txt").isFile());
            assertTrue(new File(restored, "nested/empty").isDirectory());
        }
    }
}
