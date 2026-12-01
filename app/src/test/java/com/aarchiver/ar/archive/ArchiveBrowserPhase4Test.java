package com.aarchiver.ar.archive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.util.PreferencesManager.SortMode;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ArchiveBrowserPhase4Test {

    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void browsesZipHierarchyWithoutExtracting() throws Exception {
        File archive = createMultiFolderArchive(ArchiveFormatDetector.Format.ZIP, "sample.zip");
        ArchiveBrowserEngine.ScanResult scan = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false));
        assertEquals(ArchiveBrowserEngine.Status.SUCCESS, scan.status);
        assertNotNull(scan.index);
        assertFalse(scan.index.isSingleStream());

        List<ArchiveEntryItem> root = scan.index.getChildren("", SortMode.NAME_AZ, true);
        assertEquals(2, root.size());
        assertTrue(root.get(0).isDirectory());
        assertEquals("docs", root.get(0).getName());
        assertFalse(root.get(1).isDirectory());
        assertEquals("readme.txt", root.get(1).getName());

        List<ArchiveEntryItem> docs = scan.index.getChildren("docs", SortMode.NAME_AZ, true);
        assertEquals(2, docs.size());
        assertTrue(docs.get(0).isDirectory());
        assertEquals("empty", docs.get(0).getName());
        assertEquals("guide.txt", docs.get(1).getName());

        List<FileNavigation.BreadcrumbSegment> crumbs =
                ArchiveIndex.buildBreadcrumbs("sample.zip", "docs/empty");
        assertEquals(3, crumbs.size());
        assertEquals("", crumbs.get(0).fullPath);
        assertEquals("docs", crumbs.get(1).fullPath);
        assertEquals("docs/empty", crumbs.get(2).fullPath);
    }

    @Test
    public void browses7zTarTarGzSingleStreamsAndRejectsRar() throws Exception {
        for (ArchiveFormatDetector.Format format : Arrays.asList(
                ArchiveFormatDetector.Format.SEVEN_Z,
                ArchiveFormatDetector.Format.TAR,
                ArchiveFormatDetector.Format.TAR_GZ)) {
            File archive = createMultiFolderArchive(format, "test" + format.suffix);
            ArchiveBrowserEngine.ScanResult scan = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false));
            assertEquals(format.label, ArchiveBrowserEngine.Status.SUCCESS, scan.status);
            assertNotNull(scan.index);
            assertTrue(scan.index.hasFolder("docs"));
            assertNotNull(scan.index.getEntry("docs/guide.txt"));
        }

        File text = temporary.newFile("note.txt");
        Files.write(text.toPath(), "single stream payload".getBytes(StandardCharsets.UTF_8));
        for (ArchiveFormatDetector.Format format : Arrays.asList(
                ArchiveFormatDetector.Format.GZIP,
                ArchiveFormatDetector.Format.BZIP2,
                ArchiveFormatDetector.Format.XZ)) {
            File archive = new File(temporary.getRoot(), "note.txt" + format.suffix);
            assertEquals(ArchiveManager.Outcome.SUCCESS,
                    ArchiveManager.create(Collections.singletonList(text), archive, format,
                            ArchiveManager.Level.NORMAL, null, null).outcome);
            ArchiveBrowserEngine.ScanResult scan = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false));
            assertEquals(format.label, ArchiveBrowserEngine.Status.SUCCESS, scan.status);
            assertTrue(scan.index.isSingleStream());
            assertEquals(1, scan.index.getTotalFiles());
        }

        File rar = temporary.newFile("sample.rar");
        ArchiveBrowserEngine.ScanResult rarScan = ArchiveBrowserEngine.scan(rar, null, new AtomicBoolean(false));
        assertEquals(ArchiveBrowserEngine.Status.UNSUPPORTED, rarScan.status);
    }

    @Test
    public void selectiveExtractionExtractsOnlyChosenFilesAndFolders() throws Exception {
        for (ArchiveFormatDetector.Format format : Arrays.asList(
                ArchiveFormatDetector.Format.ZIP,
                ArchiveFormatDetector.Format.SEVEN_Z,
                ArchiveFormatDetector.Format.TAR,
                ArchiveFormatDetector.Format.TAR_GZ)) {
            File archive = createMultiFolderArchive(format, "sel" + format.suffix);
            ArchiveIndex index = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false)).index;

            File oneFileDest = temporary.newFolder("one-" + format.name());
            ArchiveEntryItem guide = index.getEntry("docs/guide.txt");
            ArchiveExtractor.ExtractionResult oneRes = ArchiveExtractor.extractSelected(
                    archive, oneFileDest, Collections.singletonList(guide), "docs",
                    null, null, null, null);
            assertEquals(ArchiveManager.Outcome.SUCCESS, oneRes.outcome);
            assertTrue(new File(oneFileDest, "guide.txt").isFile());
            assertFalse(new File(oneFileDest, "readme.txt").exists());

            File folderDest = temporary.newFolder("folder-" + format.name());
            ArchiveEntryItem docsDir = index.getEntry("docs");
            ArchiveExtractor.ExtractionResult dirRes = ArchiveExtractor.extractSelected(
                    archive, folderDest, Collections.singletonList(docsDir), "",
                    null, null, null, null);
            assertEquals(ArchiveManager.Outcome.SUCCESS, dirRes.outcome);
            assertTrue(new File(folderDest, "docs/guide.txt").isFile());
            assertTrue(new File(folderDest, "docs/empty").isDirectory());
            assertFalse(new File(folderDest, "readme.txt").exists());
        }
    }

    @Test
    public void encryptedZipPasswordVerificationAndSelectiveExtract() throws Exception {
        File root = temporary.newFolder("enc-src");
        File secret = new File(root, "secret.txt");
        Files.write(secret.toPath(), "top secret data".getBytes(StandardCharsets.UTF_8));
        File other = new File(root, "other.txt");
        Files.write(other.toPath(), "other data".getBytes(StandardCharsets.UTF_8));

        File archive = new File(temporary.getRoot(), "encrypted.zip");
        ArchiveManager.Result created = ArchiveManager.create(
                Arrays.asList(secret, other), archive, ArchiveFormatDetector.Format.ZIP,
                ArchiveManager.Level.NORMAL, "pass1234".toCharArray(), null);
        assertEquals(ArchiveManager.Outcome.SUCCESS, created.outcome);

        ArchiveBrowserEngine.ScanResult scan = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false));
        assertEquals(ArchiveBrowserEngine.Status.SUCCESS, scan.status);
        assertTrue(scan.index.isEncrypted());

        assertEquals(ArchiveBrowserEngine.Status.WRONG_PASSWORD,
                ArchiveBrowserEngine.verifyZipPassword(archive, "bad".toCharArray()));
        assertEquals(ArchiveBrowserEngine.Status.SUCCESS,
                ArchiveBrowserEngine.verifyZipPassword(archive, "pass1234".toCharArray()));

        File outBad = temporary.newFolder("enc-bad");
        ArchiveEntryItem secretEntry = scan.index.getEntry("secret.txt");
        ArchiveExtractor.ExtractionResult badExtract = ArchiveExtractor.extractSelected(
                archive, outBad, Collections.singletonList(secretEntry), "",
                "bad".toCharArray(), null, null, null);
        assertEquals(ArchiveManager.Outcome.FAILED, badExtract.outcome);
        assertTrue(badExtract.wrongPassword);

        File outGood = temporary.newFolder("enc-good");
        ArchiveExtractor.ExtractionResult goodExtract = ArchiveExtractor.extractSelected(
                archive, outGood, Collections.singletonList(secretEntry), "",
                "pass1234".toCharArray(), null, null, null);
        assertEquals(ArchiveManager.Outcome.SUCCESS, goodExtract.outcome);
        assertTrue(new File(outGood, "secret.txt").isFile());
        assertFalse(new File(outGood, "other.txt").exists());

        ArchiveExtractor.TextPreviewResult preview = ArchiveExtractor.readTextPreview(
                archive, secretEntry, "pass1234".toCharArray(), new AtomicBoolean(false));
        assertTrue(preview.success);
        assertEquals("top secret data", preview.text);
    }

    @Test
    public void searchAndFolderStatsAndCorruptAndTraversalAndScale() throws Exception {
        File archive = createMultiFolderArchive(ArchiveFormatDetector.Format.ZIP, "search.zip");
        ArchiveIndex index = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false)).index;

        List<ArchiveEntryItem> matches = index.search("guide", new AtomicBoolean(false));
        assertEquals(1, matches.size());
        assertEquals("docs/guide.txt", matches.get(0).getInternalPath());

        ArchiveIndex.FolderStats stats = index.computeFolderStats("docs", new AtomicBoolean(false));
        assertEquals(1, stats.fileCount);
        assertEquals(1, stats.folderCount);
        assertTrue(stats.totalUncompressedBytes > 0);

        File corrupt = temporary.newFile("corrupt.zip");
        Files.write(corrupt.toPath(), new byte[]{0x50, 0x4B, 0x01, 0x02, 0x00});
        assertEquals(ArchiveBrowserEngine.Status.CORRUPTED,
                ArchiveBrowserEngine.scan(corrupt, null, new AtomicBoolean(false)).status);

        // Zip Slip protection
        File slipZip = new File(temporary.getRoot(), "slip.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(slipZip))) {
            zos.putNextEntry(new ZipEntry("../../escape.txt"));
            zos.write("bad".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        ArchiveIndex slipIndex = ArchiveBrowserEngine.scan(slipZip, null, new AtomicBoolean(false)).index;
        assertTrue(slipIndex.hasUnsafeEntries());
        File slipDest = temporary.newFolder("slip-dest");
        ArchiveExtractor.ExtractionResult slipRes = ArchiveExtractor.extractSelected(
                slipZip, slipDest, slipIndex.getAllEntries(), "", null, null, null, null);
        assertEquals(ArchiveManager.Outcome.FAILED, slipRes.outcome);
        assertFalse(new File(temporary.getRoot(), "escape.txt").exists());

        // Thousands of entries + cancellation
        File bigZip = new File(temporary.getRoot(), "many.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(bigZip))) {
            for (int i = 0; i < 2500; i++) {
                zos.putNextEntry(new ZipEntry("batch_" + (i / 100) + "/item_" + i + ".txt"));
                zos.write(("entry " + i).getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        ArchiveBrowserEngine.ScanResult bigScan = ArchiveBrowserEngine.scan(bigZip, null, new AtomicBoolean(false));
        assertEquals(ArchiveBrowserEngine.Status.SUCCESS, bigScan.status);
        assertEquals(2500, bigScan.index.getTotalFiles());

        AtomicBoolean cancelled = new AtomicBoolean(true);
        assertEquals(ArchiveBrowserEngine.Status.CANCELLED,
                ArchiveBrowserEngine.scan(bigZip, null, cancelled).status);
    }

    @Test
    public void singleEntryTempPreviewCleanupWorks() throws Exception {
        File archive = createMultiFolderArchive(ArchiveFormatDetector.Format.ZIP, "temp.zip");
        ArchiveIndex index = ArchiveBrowserEngine.scan(archive, null, new AtomicBoolean(false)).index;
        ArchiveEntryItem guide = index.getEntry("docs/guide.txt");
        File cacheDir = temporary.newFolder("cache");

        ArchiveExtractor.TempExtractResult tempRes = ArchiveExtractor.extractSingleToTemp(
                archive, guide, null, cacheDir, null, new AtomicBoolean(false));
        assertTrue(tempRes.success);
        assertNotNull(tempRes.tempFile);
        assertTrue(tempRes.tempFile.isFile());

        ArchiveExtractor.cleanupTempPreviews(cacheDir);
        assertFalse(new File(cacheDir, "archive_preview").exists());
    }

    private File createMultiFolderArchive(ArchiveFormatDetector.Format format, String filename) throws Exception {
        File src = temporary.newFolder("src-" + filename);
        File docs = new File(src, "docs");
        File empty = new File(docs, "empty");
        assertTrue(empty.mkdirs());
        Files.write(new File(docs, "guide.txt").toPath(), "guide content".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(src, "readme.txt").toPath(), "root readme".getBytes(StandardCharsets.UTF_8));

        File archive = new File(temporary.getRoot(), filename);
        ArchiveManager.Result res = ArchiveManager.create(
                Arrays.asList(docs, new File(src, "readme.txt")),
                archive, format, ArchiveManager.Level.NORMAL, null, null);
        assertEquals(ArchiveManager.Outcome.SUCCESS, res.outcome);
        return archive;
    }
}
