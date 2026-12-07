package com.aarchiver.ar.archive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.aarchiver.ar.fs.FileNavigation;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ArchiveBrowserTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static final ArchiveFormatDetector.Format[] BROWSABLE = {
            ArchiveFormatDetector.Format.ZIP,
            ArchiveFormatDetector.Format.SEVEN_Z,
            ArchiveFormatDetector.Format.TAR,
            ArchiveFormatDetector.Format.TAR_GZ
    };

    // ------------------------------------------------------------------ paths

    @Test public void normalizesAndRejectsUnsafePaths() {
        assertEquals("a/b", ArchivePaths.normalize("a/b/"));
        assertEquals("a/b", ArchivePaths.normalize("/a//b"));
        assertEquals("a/b", ArchivePaths.normalize("./a/./b"));
        assertEquals("a/b", ArchivePaths.normalize("a\\b"));
        assertEquals("file.txt", ArchivePaths.normalize("file.txt"));

        for (String unsafe : new String[]{"../x", "a/../b", "a/b/..", "..\\x", "C:/x", "c:\\x", "/C:/x", "a\0b"}) {
            assertNull(unsafe, ArchivePaths.normalize(unsafe));
            assertTrue(unsafe, ArchivePaths.isUnsafe(unsafe));
        }
        for (String empty : new String[]{"", "/", "./", "//", "."}) {
            assertNull(empty, ArchivePaths.normalize(empty));
            assertFalse(empty, ArchivePaths.isUnsafe(empty));
        }
        // A dot-dot inside a longer name is just a name.
        assertEquals("a..b/c", ArchivePaths.normalize("a..b/c"));
    }

    @Test public void pathHelpersWork() {
        assertEquals("a/b", ArchivePaths.parent("a/b/c"));
        assertEquals("", ArchivePaths.parent("a"));
        assertEquals("c", ArchivePaths.name("a/b/c"));
        assertEquals("a/b", ArchivePaths.join("a", "b"));
        assertEquals("b", ArchivePaths.join("", "b"));
        assertTrue(ArchivePaths.isUnder("a", "a/b"));
        assertFalse("sibling with a shared prefix is not below", ArchivePaths.isUnder("a", "ab/c"));
        assertFalse(ArchivePaths.isUnder("a", "a"));
        assertTrue(ArchivePaths.isSameOrUnder("a", "a"));
        assertTrue(ArchivePaths.isSameOrUnder("", "anything"));
        assertEquals("c/d", ArchivePaths.relativize("a/b", "a/b/c/d"));
        assertEquals("", ArchivePaths.relativize("a/b", "a/b"));

        Set<String> selection = new HashSet<>(Arrays.asList("docs/guide", "top.txt"));
        assertTrue(ArchivePaths.isSelected(selection, "docs/guide"));
        assertTrue(ArchivePaths.isSelected(selection, "docs/guide/deep/notes.log"));
        assertTrue(ArchivePaths.isSelected(selection, "top.txt"));
        assertFalse(ArchivePaths.isSelected(selection, "docs/readme.txt"));
        assertFalse(ArchivePaths.isSelected(selection, "docs/guidebook"));
        assertTrue(ArchivePaths.isSelected(Collections.singleton(""), "anything/at/all"));

        assertEquals("docs", ArchivePaths.commonParent(Arrays.asList("docs/readme.txt", "docs/guide/intro.md")));
        assertEquals("", ArchivePaths.commonParent(Arrays.asList("docs/readme.txt", "top.txt")));
        assertEquals("docs/guide", ArchivePaths.commonParent(Collections.singletonList("docs/guide/intro.md")));
        assertEquals("", ArchivePaths.commonParent(Collections.<String>emptyList()));
    }

    // ------------------------------------------------------------------ listing

    @Test public void listsEveryBrowsableFormatWithoutExtracting() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            ArchiveIndex index = ArchiveReader.scan(archive, null, null);
            String label = format.label;

            assertEquals(label, Arrays.asList("docs", "images", "top.txt"), names(index.list("")));
            assertEquals(label, Arrays.asList("empty", "guide", "readme.txt"), names(index.list("docs")));
            assertEquals(label, Arrays.asList("deep", "intro.md"), names(index.list("docs/guide")));
            assertEquals(label, Collections.singletonList("notes.log"), names(index.list("docs/guide/deep")));
            assertEquals(label, 5, index.fileCount());
            assertEquals(label, 5, index.folderCount());
            assertEquals(label, 10, index.size());
            assertEquals(label, 12, index.get("docs/readme.txt").size());
            assertEquals(label, 5, index.get("images/logo.png").size());
            assertEquals(label, "txt", index.get("docs/readme.txt").extension());
            assertEquals(label, "", index.get("docs").extension());
            assertTrue(label, index.get("docs").isDirectory());
            assertTrue(label, index.isDirectory(""));
            assertTrue(label, index.isDirectory("docs/empty"));
            assertFalse(label, index.isDirectory("top.txt"));
            assertTrue(label, index.isUncompressedComplete());
            assertEquals(label, 12 + 7 + 10 + 5 + 9, index.uncompressedTotal());
            assertEquals(label, 0, index.unsafeCount());
            assertFalse(label, index.isTruncated());
        }
    }

    @Test public void singleStreamFormatsShowOneEntry() throws Exception {
        ArchiveFormatDetector.Format[] formats = {ArchiveFormatDetector.Format.GZIP,
                ArchiveFormatDetector.Format.BZIP2, ArchiveFormatDetector.Format.XZ};
        for (ArchiveFormatDetector.Format format : formats) {
            File source = temporary.newFile("notes-" + format.name() + ".txt");
            Files.write(source.toPath(), "single stream content".getBytes(StandardCharsets.UTF_8));
            File archive = new File(temporary.getRoot(), source.getName() + format.suffix);
            ArchiveManager.Result created = ArchiveManager.create(Collections.singletonList(source), archive,
                    format, ArchiveManager.Level.NORMAL, null, null);
            assertEquals(format.label, ArchiveManager.Outcome.SUCCESS, created.outcome);

            ArchiveIndex index = ArchiveReader.scan(archive, null, null);
            assertEquals(format.label, 1, index.size());
            ArchiveEntryInfo entry = index.list("").get(0);
            assertEquals(format.label, source.getName(), entry.name());
            assertEquals("size is not recorded by these formats", ArchiveEntryInfo.UNKNOWN, entry.size());
            assertEquals(format.label, archive.length(), entry.compressedSize());
            assertFalse(format.label, index.isUncompressedComplete());

            File destination = temporary.newFolder("single-" + format.name());
            ArchiveExtractor.Report report = extract(archive, Collections.singleton(source.getName()), "",
                    destination, null);
            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals(format.label, "single stream content", read(new File(destination, source.getName())));
        }
    }

    @Test public void foldersImpliedByPathsAreCreated() throws Exception {
        File zip = handmadeZip("implicit.zip", "a/b/c.txt", "c", "a/x.txt", "x", "root.txt", "r",
                "p/q.txt", "q", "p/", "");
        ArchiveIndex index = ArchiveReader.scan(zip, null, null);

        assertEquals(Arrays.asList("a", "p", "root.txt"), names(index.list("")));
        assertEquals(Arrays.asList("b", "x.txt"), names(index.list("a")));
        assertTrue(index.isDirectory("a/b"));
        assertTrue(index.get("a").isImplicit());
        assertTrue(index.get("a/b").isImplicit());
        assertFalse("explicit entry that arrives after its child replaces the implied folder",
                index.get("p").isImplicit());
        assertEquals(3, index.folderCount());
        assertEquals(4, index.fileCount());
    }

    @Test public void duplicateAndConflictingEntriesAreIgnoredSafely() throws Exception {
        // TAR allows repeated names and a file that is also used as a folder; the index keeps the first entry.
        File tarFile = new File(temporary.getRoot(), "dupes.tar");
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new FileOutputStream(tarFile))) {
            putTarFile(tar, "a.txt", "first");
            putTarFile(tar, "a.txt", "second");
            putTarFile(tar, "f", "file");
            putTarFile(tar, "f/child.txt", "x");
            tar.finish();
        }
        ArchiveIndex index = ArchiveReader.scan(tarFile, null, null);
        assertEquals(Arrays.asList("a.txt", "f"), names(index.list("")));
        assertEquals(5, index.get("a.txt").size());
        assertFalse(index.get("f").isDirectory());
        assertEquals(2, index.duplicateCount());
    }

    @Test public void foldersComeFirstAndNamesSortIgnoringCase() throws Exception {
        File tarFile = new File(temporary.getRoot(), "order.tar");
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new FileOutputStream(tarFile))) {
            for (String name : new String[]{"b.txt", "A.txt", "c.txt", "Zdir/x.txt", "adir/y.txt", "Bdir/z.txt",
                    "a10.txt", "a2.txt", "file.txt", "File.txt"}) {
                putTarFile(tar, name, "x");
            }
            tar.finish();
        }
        ArchiveIndex index = ArchiveReader.scan(tarFile, null, null);
        assertEquals(Arrays.asList("adir", "Bdir", "Zdir", "A.txt", "a10.txt", "a2.txt", "b.txt", "c.txt",
                "File.txt", "file.txt"), names(index.list("")));
    }

    // ------------------------------------------------------------------ navigation

    @Test public void navigationAndBreadcrumbs() {
        ArchiveBrowserState state = new ArchiveBrowserState();
        assertTrue(state.isRoot());
        assertFalse("cannot go above the root", state.goUp());

        state.open("docs/guide/deep");
        List<FileNavigation.BreadcrumbSegment> crumbs = state.breadcrumbs("archive.zip");
        assertEquals(4, crumbs.size());
        assertEquals("archive.zip", crumbs.get(0).title);
        assertEquals("", crumbs.get(0).fullPath);
        assertEquals("docs", crumbs.get(1).title);
        assertEquals("docs", crumbs.get(1).fullPath);
        assertEquals("guide", crumbs.get(2).title);
        assertEquals("docs/guide", crumbs.get(2).fullPath);
        assertEquals("deep", crumbs.get(3).title);
        assertEquals("docs/guide/deep", crumbs.get(3).fullPath);

        assertTrue(state.goUp());
        assertEquals("docs/guide", state.currentPath());
        state.goRoot();
        assertTrue(state.isRoot());
        assertEquals(1, state.breadcrumbs("x").size());
    }

    @Test public void selectionSurvivesNavigationAndTracksCommonParent() throws Exception {
        ArchiveIndex index = ArchiveReader.scan(fixtureArchive(ArchiveFormatDetector.Format.ZIP, null), null, null);
        ArchiveSelection selection = new ArchiveSelection();
        assertFalse(selection.isActive());

        assertTrue(selection.toggle("docs/readme.txt"));
        assertTrue(selection.toggle("docs/guide/intro.md"));
        assertEquals(2, selection.count());
        assertEquals("docs", selection.commonParent());
        assertNull("two entries selected", selection.single());

        assertFalse(selection.toggle("docs/guide/intro.md"));
        assertEquals("docs/readme.txt", selection.single());

        Set<String> copy = selection.snapshot();
        selection.clear();
        assertEquals("snapshot is independent", 1, copy.size());
        assertFalse(selection.isActive());

        selection.addAll(index.list("docs"));
        assertEquals(3, selection.count());
        selection.add("gone/forever.txt");
        selection.retainExisting(index);
        assertFalse(selection.contains("gone/forever.txt"));
        assertTrue(selection.contains("docs/guide"));
    }

    // ------------------------------------------------------------------ selective extraction

    @Test public void extractsOnlyTheSelectedFile() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            File destination = temporary.newFolder("file-" + format.name());
            ArchiveExtractor.Report report = extract(archive,
                    Collections.singleton("docs/guide/intro.md"), "docs/guide", destination, null);

            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals(format.label, 1, report.filesExtracted);
            assertEquals(format.label, "# intro", read(new File(destination, "intro.md")));
            assertEquals(format.label + " must not extract unrelated entries", 1, destination.list().length);
        }
    }

    @Test public void extractsSelectedFolderRecursivelyKeepingRelativeStructure() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            File destination = temporary.newFolder("folder-" + format.name());
            ArchiveExtractor.Report report = extract(archive,
                    Collections.singleton("docs/guide"), "docs", destination, null);

            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals(format.label, "# intro", read(new File(destination, "guide/intro.md")));
            assertEquals(format.label, "deep notes", read(new File(destination, "guide/deep/notes.log")));
            assertFalse(format.label, new File(destination, "readme.txt").exists());
            assertFalse(format.label, new File(destination, "empty").exists());
            assertFalse(format.label, new File(destination, "docs").exists());
        }
    }

    @Test public void multipleSelectionsUseTheirCommonParent() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            List<String> sameFolder = Arrays.asList("docs/readme.txt", "docs/guide/intro.md");
            File first = temporary.newFolder("multi-a-" + format.name());
            ArchiveExtractor.Report a = extract(archive, sameFolder, ArchivePaths.commonParent(sameFolder), first, null);
            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, a.status);
            assertEquals(format.label, "hello readme", read(new File(first, "readme.txt")));
            assertEquals(format.label, "# intro", read(new File(first, "guide/intro.md")));

            List<String> acrossFolders = Arrays.asList("docs/readme.txt", "top.txt");
            File second = temporary.newFolder("multi-b-" + format.name());
            ArchiveExtractor.Report b = extract(archive, acrossFolders, ArchivePaths.commonParent(acrossFolders), second, null);
            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, b.status);
            assertEquals(format.label, "hello readme", read(new File(second, "docs/readme.txt")));
            assertEquals(format.label, "top level", read(new File(second, "top.txt")));
            assertFalse(format.label, new File(second, "images").exists());
        }
    }

    @Test public void extractsTheContentsOfTheCurrentFolder() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            File destination = temporary.newFolder("current-" + format.name());
            ArchiveExtractor.Report report = extract(archive, Collections.singleton("docs"), "docs", destination, null);

            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals(format.label, "hello readme", read(new File(destination, "readme.txt")));
            assertEquals(format.label, "deep notes", read(new File(destination, "guide/deep/notes.log")));
            assertTrue(format.label + " keeps empty folders", new File(destination, "empty").isDirectory());
            assertFalse(format.label, new File(destination, "docs").exists());
            assertFalse(format.label, new File(destination, "top.txt").exists());
        }
    }

    @Test public void rootSelectionExtractsEverythingWithItsStructure() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            File archive = fixtureArchive(format, null);
            File destination = temporary.newFolder("all-" + format.name());
            ArchiveExtractor.Report report = extract(archive, Collections.singleton(""), "", destination, null);

            assertEquals(format.label, ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals(format.label, 5, report.filesExtracted);
            assertEquals(format.label, "hello readme", read(new File(destination, "docs/readme.txt")));
            assertEquals(format.label, "top level", read(new File(destination, "top.txt")));
            assertEquals(format.label, 5, new File(destination, "images/logo.png").length());
        }
    }

    @Test public void selectionOfAMissingEntryExtractsNothing() throws Exception {
        File archive = fixtureArchive(ArchiveFormatDetector.Format.TAR, null);
        File destination = temporary.newFolder("missing");
        ArchiveExtractor.Report report = extract(archive, Collections.singleton("does/not/exist.txt"), "does/not", destination, null);
        assertEquals(ArchiveExtractor.Status.SUCCESS, report.status);
        assertEquals(0, report.filesExtracted);
        assertEquals(0, destination.list().length);
    }

    @Test public void emptySelectionIsRejected() throws Exception {
        File archive = fixtureArchive(ArchiveFormatDetector.Format.ZIP, null);
        ArchiveExtractor.Report report = extract(archive, Collections.<String>emptySet(), "", temporary.newFolder("none"), null);
        assertEquals(ArchiveExtractor.Status.FAILED, report.status);
    }

    // ------------------------------------------------------------------ encryption

    @Test public void encryptedZipListsWithoutPasswordAndNeedsOneToExtract() throws Exception {
        File archive = fixtureArchive(ArchiveFormatDetector.Format.ZIP, "secret".toCharArray());
        ArchiveIndex index = ArchiveReader.scan(archive, null, null);

        assertEquals("listing needs no password", Arrays.asList("docs", "images", "top.txt"), names(index.list("")));
        assertEquals(5, index.encryptedCount());
        assertTrue(index.get("docs/readme.txt").isEncrypted());
        assertTrue(index.selectionHasEncrypted(Collections.singleton("docs")));
        assertFalse("folders without encrypted files inside", index.selectionHasEncrypted(Collections.singleton("docs/empty")));

        File destination = temporary.newFolder("enc");
        ArchiveExtractor.Report missing = extract(archive, Collections.singleton("docs"), "", destination, null);
        assertEquals(ArchiveExtractor.Status.PASSWORD_REQUIRED, missing.status);
        assertEquals("nothing may be written before the password is known", 0, destination.list().length);

        ArchiveExtractor.Report wrong = extract(archive, Collections.singleton("docs"), "", destination, "nope".toCharArray());
        assertEquals(ArchiveExtractor.Status.WRONG_PASSWORD, wrong.status);
        assertEquals(0, destination.list().length);

        char[] password = "secret".toCharArray();
        ArchiveExtractor.Report good = extract(archive, Collections.singleton("docs/readme.txt"), "docs", destination, password);
        assertEquals(ArchiveExtractor.Status.SUCCESS, good.status);
        assertEquals("hello readme", read(new File(destination, "readme.txt")));
        assertEquals("password array is wiped after use", '\0', password[0]);
    }

    @Test public void passwordInputIsOnlyOfferedForZipsThatReallyAreEncrypted() throws Exception {
        for (ArchiveFormatDetector.Format format : BROWSABLE) {
            assertFalse(format.label + " without a password",
                    ArchiveManager.isPasswordProtected(fixtureArchive(format, null)));
        }
        File plainZip = fixtureArchive(ArchiveFormatDetector.Format.ZIP, null);
        assertEquals("no encrypted entries are reported for a plain ZIP", 0,
                ArchiveReader.scan(plainZip, null, null).encryptedCount());
        assertTrue(ArchiveManager.isPasswordProtected(fixtureArchive(ArchiveFormatDetector.Format.ZIP, "secret".toCharArray())));

        // A plain ZIP never asks for a password, whether or not the caller happens to pass one.
        for (char[] supplied : new char[][]{null, "unneeded".toCharArray()}) {
            File out = temporary.newFolder();
            ArchiveExtractor.Report report = extract(plainZip, Collections.singleton("docs/readme.txt"), "docs", out, supplied);
            assertEquals(ArchiveExtractor.Status.SUCCESS, report.status);
            assertEquals("hello readme", read(new File(out, "readme.txt")));
        }

        File missing = new File(temporary.getRoot(), "missing.zip");
        File empty = temporary.newFile("empty-check.zip");
        File garbage = new File(temporary.getRoot(), "garbage.zip");
        Files.write(garbage.toPath(), "not a zip at all".getBytes(StandardCharsets.UTF_8));
        assertFalse(ArchiveManager.isPasswordProtected(missing));
        assertFalse(ArchiveManager.isPasswordProtected(empty));
        assertFalse(ArchiveManager.isPasswordProtected(garbage));
        assertFalse(ArchiveManager.isPasswordProtected(null));
    }

    @Test public void zipWithSomeEncryptedEntriesOnlyAsksWhenAnEncryptedEntryIsSelected() throws Exception {
        File plain = temporary.newFile("plain.txt");
        write(plain, "open");
        File secret = temporary.newFile("secret.txt");
        write(secret, "closed");
        File mixed = new File(temporary.getRoot(), "mixed.zip");
        new ZipFile(mixed).addFile(plain);
        ZipParameters locked = new ZipParameters();
        locked.setEncryptFiles(true);
        locked.setEncryptionMethod(EncryptionMethod.AES);
        locked.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
        new ZipFile(mixed, "pw".toCharArray()).addFile(secret, locked);

        assertTrue(ArchiveManager.isPasswordProtected(mixed));
        ArchiveIndex index = ArchiveReader.scan(mixed, null, null);
        assertEquals(1, index.encryptedCount());
        assertFalse(index.get("plain.txt").isEncrypted());
        assertTrue(index.get("secret.txt").isEncrypted());

        File out = temporary.newFolder();
        assertEquals("no password needed for the plain entry", ArchiveExtractor.Status.SUCCESS,
                extract(mixed, Collections.singleton("plain.txt"), "", out, null).status);
        assertEquals("open", read(new File(out, "plain.txt")));

        File blocked = temporary.newFolder();
        assertEquals(ArchiveExtractor.Status.PASSWORD_REQUIRED,
                extract(mixed, Collections.singleton("secret.txt"), "", blocked, null).status);
        assertEquals(ArchiveExtractor.Status.PASSWORD_REQUIRED,
                extract(mixed, Collections.singleton(""), "", blocked, null).status);
        assertEquals(0, blocked.list().length);

        assertEquals(ArchiveExtractor.Status.SUCCESS,
                extract(mixed, Collections.singleton("secret.txt"), "", blocked, "pw".toCharArray()).status);
        assertEquals("closed", read(new File(blocked, "secret.txt")));
    }

    @Test public void plainSevenZipIsNotMistakenForEncrypted() throws Exception {
        File archive = fixtureArchive(ArchiveFormatDetector.Format.SEVEN_Z, null);
        assertEquals(0, ArchiveReader.scan(archive, null, null).encryptedCount());
    }

    @Test public void encryptedSevenZipIsListedButReportedAsUnsupportedWhenExtracting() throws Exception {
        File source = temporary.newFile("secret.txt");
        write(source, "classified");
        File archive = new File(temporary.getRoot(), "locked.7z");
        try (SevenZOutputFile out = new SevenZOutputFile(archive, "pw".toCharArray())) {
            SevenZArchiveEntry entry = out.createArchiveEntry(source, "secret.txt");
            out.putArchiveEntry(entry);
            out.write("classified".getBytes(StandardCharsets.UTF_8));
            out.closeArchiveEntry();
        }

        ArchiveIndex index = ArchiveReader.scan(archive, null, null);
        assertEquals(Collections.singletonList("secret.txt"), names(index.list("")));
        assertEquals(1, index.encryptedCount());
        assertTrue(index.get("secret.txt").isEncrypted());

        File destination = temporary.newFolder("locked-out");
        ArchiveExtractor.Report report = extract(archive, Collections.singleton(""), "", destination, null);
        assertEquals(ArchiveExtractor.Status.FAILED, report.status);
        assertTrue(report.message, report.message.contains("encrypted"));
        assertEquals("nothing is written for an encrypted 7Z", 0, destination.list().length);
    }

    // ------------------------------------------------------------------ safety

    @Test public void unsafeZipEntriesAreHiddenAndNeverExtracted() throws Exception {
        File zip = handmadeZip("evil.zip", "../escaped.txt", "bad", "safe/ok.txt", "fine", "..\\winescape.txt", "bad",
                "C:/absolute.txt", "bad");
        ArchiveIndex index = ArchiveReader.scan(zip, null, null);
        assertEquals(3, index.unsafeCount());
        assertEquals(Collections.singletonList("safe"), names(index.list("")));

        File outer = temporary.newFolder("outer");
        File destination = new File(outer, "out");
        ArchiveExtractor.Report report = extract(zip, Collections.singleton(""), "", destination, null);

        assertEquals(ArchiveExtractor.Status.PARTIAL, report.status);
        assertEquals(1, report.filesExtracted);
        assertEquals(3, report.rejected);
        assertEquals("fine", read(new File(destination, "safe/ok.txt")));
        assertFalse(new File(outer, "escaped.txt").exists());
        assertFalse(new File(outer, "winescape.txt").exists());
        assertFalse(new File(destination, "absolute.txt").exists());
        assertEquals("only the safe folder was created", 1, destination.list().length);
    }

    @Test public void unsafeTarEntriesAndLinksAreNeverExtracted() throws Exception {
        File tarFile = new File(temporary.getRoot(), "hostile.tar");
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new FileOutputStream(tarFile))) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            putTarFile(tar, "../evil.txt", "evil");
            putTarFile(tar, "target.txt", "real");
            TarArchiveEntry symlink = new TarArchiveEntry("link", TarConstants.LF_SYMLINK);
            symlink.setLinkName("target.txt");
            tar.putArchiveEntry(symlink);
            tar.closeArchiveEntry();
            tar.finish();
        }
        ArchiveIndex index = ArchiveReader.scan(tarFile, null, null);
        assertEquals(1, index.unsafeCount());
        assertEquals(1, index.linkCount());
        assertTrue(index.get("link").isLink());

        File outer = temporary.newFolder("tar-outer");
        File destination = new File(outer, "out");
        ArchiveExtractor.Report report = extract(tarFile, Collections.singleton(""), "", destination, null);

        assertEquals(ArchiveExtractor.Status.PARTIAL, report.status);
        assertEquals(1, report.filesExtracted);
        assertEquals(2, report.rejected);
        assertEquals("real", read(new File(destination, "target.txt")));
        assertFalse("links are never created", Files.exists(new File(destination, "link").toPath(),
                java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertFalse(new File(outer, "evil.txt").exists());
    }

    @Test public void existingFilesAreNotOverwrittenWithoutAConflictDialog() throws Exception {
        File archive = fixtureArchive(ArchiveFormatDetector.Format.ZIP, null);
        File destination = temporary.newFolder("conflict");
        Files.write(new File(destination, "readme.txt").toPath(), "keep me".getBytes(StandardCharsets.UTF_8));

        ArchiveExtractor.Report report = extract(archive, Collections.singleton("docs/readme.txt"), "docs", destination, null);

        assertEquals(ArchiveExtractor.Status.FAILED, report.status);
        assertEquals(1, report.failed);
        assertEquals("keep me", read(new File(destination, "readme.txt")));
        assertFalse(report.issues.isEmpty());
        assertEquals("no temporary files are left behind", 1, destination.list().length);
    }

    // ------------------------------------------------------------------ search and statistics

    @Test public void searchMatchesNamesExtensionsAndFolderPaths() throws Exception {
        ArchiveIndex index = ArchiveReader.scan(fixtureArchive(ArchiveFormatDetector.Format.ZIP, null), null, null);

        assertEquals(Collections.singletonList("docs/readme.txt"), paths(index.search("readme", 100, null)));
        assertEquals("case-insensitive", Collections.singletonList("docs/readme.txt"),
                paths(index.search("README", 100, null)));
        assertEquals(Collections.singletonList("docs/guide/intro.md"), paths(index.search("*.md", 100, null)));
        assertEquals(Collections.singletonList("docs/guide/deep/notes.log"), paths(index.search(".log", 100, null)));
        assertEquals(0, index.search("does-not-exist", 100, null).items.size());
        assertEquals(0, index.search("   ", 100, null).items.size());

        List<String> byFolder = paths(index.search("guide", 100, null));
        assertEquals("the folder named guide ranks first", "docs/guide", byFolder.get(0));
        assertTrue(byFolder.contains("docs/guide/intro.md"));
        assertTrue(byFolder.contains("docs/guide/deep/notes.log"));

        assertEquals("a query with a slash matches folder paths", Arrays.asList("docs/guide/deep", "docs/guide/deep/notes.log"),
                paths(index.search("guide/deep", 100, null)));
    }

    @Test public void searchCanBeCancelled() throws Exception {
        ArchiveIndex index = ArchiveReader.scan(fixtureArchive(ArchiveFormatDetector.Format.ZIP, null), null, null);
        ArchiveIndex.SearchResult result = index.search("a", 100, new AtomicBoolean(true));
        assertTrue(result.cancelled);
        assertTrue(result.items.isEmpty());
    }

    @Test public void folderStatisticsAreRecursive() throws Exception {
        ArchiveIndex index = ArchiveReader.scan(fixtureArchive(ArchiveFormatDetector.Format.TAR, null), null, null);

        ArchiveIndex.FolderStats docs = index.folderStats("docs", null);
        assertEquals(3, docs.files);
        assertEquals(3, docs.folders);
        assertEquals(12 + 7 + 10, docs.bytes);
        assertTrue(docs.bytesComplete);

        ArchiveIndex.FolderStats everything = index.folderStats("", null);
        assertEquals(5, everything.files);
        assertEquals(5, everything.folders);
        assertEquals(43, everything.bytes);

        assertEquals(12 + 7 + 10, index.selectedBytes(Collections.singleton("docs"), null));
        assertEquals(12 + 9, index.selectedBytes(Arrays.asList("docs/readme.txt", "top.txt"), null));
    }

    // ------------------------------------------------------------------ large archives

    @Test public void thousandsOfEntriesStayBrowsable() throws Exception {
        File zip = new File(temporary.getRoot(), "large.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            for (int folder = 0; folder < 60; folder++) {
                for (int file = 0; file < 100; file++) {
                    out.putNextEntry(new ZipEntry("dir" + folder + "/file" + file + ".txt"));
                    out.write(('a' + (file % 26)));
                    out.closeEntry();
                }
            }
        }
        final List<Long> progress = new ArrayList<>();
        ArchiveIndex index = ArchiveReader.scan(zip, new ArchiveReader.ScanListener() {
            @Override public void onProgress(long entriesSeen) {
                progress.add(entriesSeen);
            }
        }, null);

        assertEquals(6000, index.fileCount());
        assertEquals(60, index.folderCount());
        assertEquals(60, index.childCount(""));
        assertEquals(100, index.list("dir7").size());
        assertEquals("file0.txt", index.list("dir7").get(0).name());
        assertEquals("file99.txt", index.list("dir7").get(index.list("dir7").size() - 1).name());
        assertFalse("progress is reported while scanning", progress.isEmpty());
        assertEquals(6000L, (long) progress.get(progress.size() - 1));

        ArchiveIndex.SearchResult hits = index.search("file99", 5000, null);
        assertEquals(60, hits.items.size());
        ArchiveIndex.SearchResult many = index.search("file", 5000, null);
        assertEquals(5000, many.items.size());
        assertEquals(6000, many.totalMatches);
        assertTrue(many.truncated);

        File destination = temporary.newFolder("large-out");
        ArchiveExtractor.Report report = extract(zip, Collections.singleton("dir7"), "", destination, null);
        assertEquals(ArchiveExtractor.Status.SUCCESS, report.status);
        assertEquals(100, report.filesExtracted);
        assertEquals(100, new File(destination, "dir7").list().length);
        assertEquals("only the selected folder is extracted", 1, destination.list().length);
    }

    @Test public void sequentialFormatsStopEarlyOnceEverySelectedFileWasFound() throws Exception {
        File tarFile = new File(temporary.getRoot(), "many.tar");
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new FileOutputStream(tarFile))) {
            for (int i = 0; i < 2000; i++) putTarFile(tar, "f/file" + i + ".txt", "content" + i);
            tar.finish();
        }
        ArchiveIndex index = ArchiveReader.scan(tarFile, null, null);
        assertEquals(2000, index.fileCount());

        File destination = temporary.newFolder("many-out");
        ArchiveExtractor.Report report = extract(tarFile, Arrays.asList("f/file3.txt", "f/file1999.txt"), "f", destination, null);
        assertEquals(ArchiveExtractor.Status.SUCCESS, report.status);
        assertEquals(2, report.filesExtracted);
        assertEquals("content3", read(new File(destination, "file3.txt")));
        assertEquals("content1999", read(new File(destination, "file1999.txt")));
        assertEquals(2, destination.list().length);
    }

    // ------------------------------------------------------------------ cancellation and damaged input

    @Test public void cancellationStopsScanningAndExtraction() throws Exception {
        for (ArchiveFormatDetector.Format format : new ArchiveFormatDetector.Format[]{
                ArchiveFormatDetector.Format.ZIP, ArchiveFormatDetector.Format.TAR}) {
            File archive = fixtureArchive(format, null);
            try {
                ArchiveReader.scan(archive, null, new AtomicBoolean(true));
                fail(format.label + " scan should have been cancelled");
            } catch (ArchiveBrowseException expected) {
                assertEquals(ArchiveBrowseException.Kind.CANCELLED, expected.kind);
            }

            File destination = temporary.newFolder("cancel-" + format.name());
            ArchiveExtractor.Report report = ArchiveExtractor.extract(archive, Collections.singleton(""), "",
                    destination, null, 0, null, null, null, new AtomicBoolean(true));
            assertEquals(format.label, ArchiveExtractor.Status.CANCELLED, report.status);
            assertEquals(format.label, 0, report.filesExtracted);
        }
    }

    @Test public void damagedAndUnsupportedArchivesFailCleanly() throws Exception {
        for (String name : new String[]{"bad.zip", "bad.7z", "bad.tar.gz", "bad.gz", "bad.bz2", "bad.xz", "empty.zip"}) {
            File bad = new File(temporary.getRoot(), name);
            byte[] noise = name.startsWith("empty") ? new byte[0]
                    : "this is definitely not an archive, just plain text".getBytes(StandardCharsets.UTF_8);
            Files.write(bad.toPath(), noise);
            try {
                ArchiveReader.scan(bad, null, null);
                fail(name + " should not open");
            } catch (ArchiveBrowseException expected) {
                assertEquals(name, ArchiveBrowseException.Kind.CORRUPTED, expected.kind);
            }
        }

        File rar = temporary.newFile("sample.rar");
        try {
            ArchiveReader.scan(rar, null, null);
            fail("RAR is not browsable");
        } catch (ArchiveBrowseException expected) {
            assertEquals(ArchiveBrowseException.Kind.UNSUPPORTED, expected.kind);
        }

        try {
            ArchiveReader.scan(new File(temporary.getRoot(), "missing.zip"), null, null);
            fail("missing file");
        } catch (ArchiveBrowseException expected) {
            assertEquals(ArchiveBrowseException.Kind.IO, expected.kind);
        }
    }

    // ------------------------------------------------------------------ session helpers

    @Test public void passwordManagerHandsOutIndependentCopies() {
        ArchivePasswordManager passwords = new ArchivePasswordManager();
        assertFalse(passwords.hasPassword());
        assertNull(passwords.copy());

        char[] original = "hunter2".toCharArray();
        passwords.set(original);
        original[0] = 'X';
        char[] first = passwords.copy();
        assertEquals("stored password is its own copy", "hunter2", new String(first));
        first[0] = '\0';
        assertEquals("wiping a copy does not change the stored password", "hunter2", new String(passwords.copy()));

        passwords.clear();
        assertFalse(passwords.hasPassword());
        assertNull(passwords.copy());

        passwords.set(new char[0]);
        assertFalse("an empty password is not a password", passwords.hasPassword());
    }

    @Test public void tempStoreRemovesOnlyOldSessions() throws Exception {
        File root = ArchiveTempStore.root(temporary.newFolder("cache"));
        File fresh = ArchiveTempStore.newSessionDir(root);
        File old = ArchiveTempStore.newSessionDir(root);
        Files.write(new File(old, "preview.txt").toPath(), "x".getBytes(StandardCharsets.UTF_8));
        assertTrue(old.setLastModified(System.currentTimeMillis() - 10L * 60L * 60L * 1000L));
        assertTrue(!fresh.equals(old));

        ArchiveTempStore.cleanup(root, ArchiveTempStore.DEFAULT_MAX_AGE_MILLIS, System.currentTimeMillis());

        assertTrue("recent session is kept", fresh.isDirectory());
        assertFalse("old session is removed", old.exists());
    }

    @Test public void deletingATempTreeNeverFollowsSymlinks() throws Exception {
        File outside = temporary.newFolder("outside");
        File precious = new File(outside, "precious.txt");
        Files.write(precious.toPath(), "keep".getBytes(StandardCharsets.UTF_8));

        File tree = temporary.newFolder("tree");
        File nested = new File(tree, "nested");
        assertTrue(nested.mkdirs());
        Files.write(new File(nested, "a.txt").toPath(), "a".getBytes(StandardCharsets.UTF_8));
        try {
            Files.createSymbolicLink(new File(tree, "link").toPath(), outside.toPath());
        } catch (UnsupportedOperationException | java.io.IOException unsupported) {
            // Symbolic links not available on this file system: nothing more to prove.
            ArchiveTempStore.deleteTree(tree);
            assertFalse(tree.exists());
            return;
        }
        ArchiveTempStore.deleteTree(tree);
        assertFalse(tree.exists());
        assertTrue("target of a symlink must survive", precious.isFile());
    }

    // ------------------------------------------------------------------ fixtures and helpers

    /**
     * docs/readme.txt, docs/guide/intro.md, docs/guide/deep/notes.log, docs/empty/ (folder),
     * images/logo.png (5 bytes) and top.txt, archived as three top-level sources.
     */
    private File fixtureArchive(ArchiveFormatDetector.Format format, char[] password) throws Exception {
        File root = temporary.newFolder();
        File docs = new File(root, "docs");
        assertTrue(new File(docs, "guide/deep").mkdirs());
        assertTrue(new File(docs, "empty").mkdirs());
        write(new File(docs, "readme.txt"), "hello readme");
        write(new File(docs, "guide/intro.md"), "# intro");
        write(new File(docs, "guide/deep/notes.log"), "deep notes");
        File images = new File(root, "images");
        assertTrue(images.mkdirs());
        Files.write(new File(images, "logo.png").toPath(), new byte[]{1, 2, 3, 4, 5});
        File top = new File(root, "top.txt");
        write(top, "top level");

        File archive = new File(temporary.newFolder(), "fixture" + format.suffix);
        ArchiveManager.Result created = ArchiveManager.create(Arrays.asList(docs, images, top), archive, format,
                ArchiveManager.Level.NORMAL, password, null);
        assertEquals(format.label + " fixture", ArchiveManager.Outcome.SUCCESS, created.outcome);
        return archive;
    }

    private static ArchiveExtractor.Report extract(File archive, java.util.Collection<String> selection, String base,
                                                   File destination, char[] password) {
        return ArchiveExtractor.extract(archive, selection, base, destination, password, 0, null, null, null);
    }

    private File handmadeZip(String name, String... namesAndContents) throws Exception {
        File zip = new File(temporary.getRoot(), name);
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                out.putNextEntry(new ZipEntry(namesAndContents[i]));
                if (!namesAndContents[i].endsWith("/")) {
                    out.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                }
                out.closeEntry();
            }
        }
        return zip;
    }

    private static void putTarFile(TarArchiveOutputStream tar, String name, String content) throws Exception {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(data.length);
        tar.putArchiveEntry(entry);
        tar.write(data);
        tar.closeArchiveEntry();
    }

    private static void write(File file, String content) throws Exception {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws Exception {
        assertTrue(file.getPath() + " should exist", file.isFile());
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static List<String> names(List<ArchiveEntryInfo> entries) {
        ArrayList<String> result = new ArrayList<>();
        for (ArchiveEntryInfo entry : entries) result.add(entry.name());
        return result;
    }

    private static List<String> paths(ArchiveIndex.SearchResult result) {
        ArrayList<String> list = new ArrayList<>();
        for (ArchiveEntryInfo entry : result.items) list.add(entry.path);
        return list;
    }
}
