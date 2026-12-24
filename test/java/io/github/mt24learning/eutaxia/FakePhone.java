package io.github.mt24learning.eutaxia;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** A phone made of ordinary files in a temporary folder, with one example of everything the rules must tell apart. */
final class FakePhone implements Scan.Phone {
    static final long DAY = 86_400_000L;
    static final long NOW = System.currentTimeMillis();
    final File root;
    final Map<String, String> expected = new TreeMap<>(); // path -> group
    static final Set<String> APPS = new HashSet<>(Arrays.asList("com.whatsapp", "com.spotify.music", "com.huawei.photos", "org.maps", "com.snaptube.premium", "org.telegram"));

    FakePhone(File root) throws IOException {
        this.root = root;
        // safe
        put("installers", "Download/anesis-1.0.apk", 4_000_000, 2);
        put("leftovers", "Android/data/com.old.game", "Android/data/com.old.game/files/level1.pak", 30_000_000, 90);
        put("leftovers", "Android/obb/com.old.game", "Android/obb/com.old.game/main.obb", 45_000_000, 90);
        put("previews", "DCIM/.thumbnails", "DCIM/.thumbnails/1.jpg", 300_000, 1);
        put("previews", "Pictures/.Gallery2/thumbnail_cache", "Pictures/.Gallery2/thumbnail_cache/thumbnail.db", 14_910_000, 2);
        file("Pictures/.Gallery2/thumbnail_cache/thumbnail.db-wal", 3_530_000, 1);
        file("Pictures/.Gallery2/thumbnail_cache/thumbnail.db-shm", 32_768, 1);
        put("temporary", "Android/data/org.maps/cache", "Android/data/org.maps/cache/tiles/77/a", 8_000_000, 5);
        put("temporary", "SomeApp/image_cache", "SomeApp/image_cache/8/xyz", 500_000, 5);
        put("unfinished", "Download/film.mp4.crdownload", 9_000_000, 20);
        put("empty", "snaptube/download/SnapTube Audio/FUNK CRIMINAL(MP3_160K).mp3", 22, 260);
        put("empty", "snaptube/download/SnapTube Audio/SABI_ MIA B.mp3", 2_210, 57);
        put("logs", "SomeApp/run.log", 70_000, 40);
        // your call
        put("big", "Movies/holiday.mp4", 205_000_000, 30);
        put("whatsapp", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-20250811.mp4", 6_000_000, 500);
        put("whatsapp", "WhatsApp/Media/WhatsApp Images/Sent/IMG-20250101.jpg", 200_000, 700);
        put("copies", "Download/IMG_2041 (1).jpg", 3_000_000, 3);
        put("copies", "WhatsApp/Media/WhatsApp Images/IMG-2041.jpg", 3_000_000, 2);
        put("newInstallers", "Download/unknown-app.apk", 5_000_000, 10);
        put("newInstallers", "Download/bundle.xapk", 5_100_000, 10);
        put("oldFolders", "Android/media/com.recorder", "Android/media/com.recorder/Interview with father.m4a", 2_000_000, 400);
        put("downloads", "Download/report-2025.pdf", 900_000, 300);
        put("screenshots", "Pictures/Screenshots/Screenshot_2025.jpg", 700_000, 500);
        // what the testers found: names that promise too much
        put("chats", "Android/media/com.whatsapp.w4b", "Android/media/com.whatsapp.w4b/WhatsApp Business/Databases/msgstore.db.crypt15", 300_000, 9);
        put("oldFolders", "Android/data/com.gone.notes", "Android/data/com.gone.notes/files/diary.db", 200_000, 60);
        put("personal", "Pictures/Photos cache/mariage.jpg", 1_300_000, 700);
        put("personal", "Documents/Geo cache/memoire.docx", 400_000, 700);
        put("personal", "Recordings/.cache/Papa 2025.m4a", 1_700_000, 500);
        put("unknown", "DCIM/Camera/VID_20261201.mp4.tmp", 2_600_000, 23);
        put("unknown", "Documents/novel.part", 90_000, 200);
        put("unknown", "Documents/journal.log", 40_000, 200);
        put("personal", "WhatsApp/Media/WhatsApp Documents/Diplome Licence.pdf", 700_000, 800);
        put("chats", "GBWhatsApp/Databases/msgstore.db.crypt14", 210_000_000, 2);
        put("chats", "Signal/Backups/signal-2026.backup", 500_000, 2);
        put("unknown", "Movies/strange.dat", 201_000_000, 2);
        put("copies", "Android/media/org.telegram/files/8841.jpg", 1_900_000, 900);
        put("personal", "Pictures/Mariage/IMG_8841.jpg", 1_900_000, 30);
        put("bins", "DCIM/Camera/.trashed-1767225600-IMG_1.jpg", 2_100_000, 12);
        put("bins", "Pictures/.trash", "Pictures/.trash/IMG_9.jpg", 2_200_000, 12);
        put("records", "Pictures/.trash/trash_database", 24_580, 1);
        // keep
        put("personal", "DCIM/Camera/IMG_2041.jpg", 3_000_000, 40);
        put("personal", "Music/Iron.mp3", 5_300_000, 300);
        put("personal", "Documents/thesis.docx", 1_200_000, 900);
        put("personal", "Download/new.pdf", 800_000, 10);
        put("personal", "Download/Books/old-book.epub", 2_500_000, 900);
        put("personal", "Pictures/tiny-icon.png", 900, 50);
        put("personal", "WhatsApp/Media/WhatsApp Images/IMG-2026.jpg", 210_000, 20);
        put("personal", "Pictures/Screenshots/Screenshot_now.jpg", 600_000, 5);
        put("chats", "WhatsApp/Databases/msgstore.db.crypt14", 40_000_000, 1);
        put("chats", "Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-20.1.db.crypt15", 41_000_000, 4);
        put("records", "SomeApp/trash_database", 24_580, 23);
        put("records", "SomeApp/trash_database-shm", 32_768, 1);
        put("records", "SomeApp/notes.sqlite", 90_000, 1);
        put("inUse", "Android/data/com.spotify.music/files/spotifycache/Storage/ab.file", 25_000_000, 3);
        put("inUse", "Android/data/org.maps/files/exoplayer_cache/offline.exo", 26_000_000, 3);
        put("inUse", "WhatsApp/Media/WhatsApp Stickers/STK-2024.webp", 60_000, 800);
        put("markers", "WhatsApp/Media/WhatsApp AI Editor Cache/.nomedia".replace(" Cache", ""), 0, 2);
        put("unknown", "SomeApp/77/P9D1_eguP", 2_960, 2);
        put("unknown", "Download/fresh.part", 2_000_000, 1);
        file("Download/.nomedia", 0, 1); expected.put("Download/.nomedia", "markers");
    }

    private void put(String group, String path, long size, int days) throws IOException { put(group, path, path, size, days); }

    private void put(String group, String judged, String path, long size, int days) throws IOException {
        file(path, size, days);
        expected.put(judged, group);
    }

    private void file(String path, long size, int days) throws IOException {
        File file = new File(root, path);
        file.getParentFile().mkdirs();
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.setLength(size);
            // the three pictures "2041" are the same to the last byte; everything else differs
            if (size > 100) { out.seek(size / 2); out.writeUTF(path.contains("2041") ? "2041" : path.contains("8841") ? "8841" : path.substring(Math.max(0, path.length() - 20))); }
            if (path.endsWith(".png")) { out.seek(0); out.writeUTF("REAL"); }
        }
        file.setLastModified(NOW - days * DAY);
    }

    @Override public boolean hasApp(String id) { return APPS.contains(id); }
    @Override public String appName(String id) { return id.equals("org.maps") ? "Maps" : id; }
    @Override public boolean alreadyInstalled(File installer) { return installer.getName().startsWith("anesis"); }
    @Override public void progress(int files) {}
    @Override public boolean playable(File media) {
        try (RandomAccessFile in = new RandomAccessFile(media, "r")) { return in.length() > 10 && in.readUTF().equals("REAL"); } catch (IOException e) { return false; }
    }

    /** Every file with its size and content, to compare before and after. */
    static Map<String, String> photograph(File root) throws IOException {
        Map<String, String> all = new TreeMap<>();
        try (java.util.stream.Stream<Path> files = Files.walk(root.toPath())) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                try (InputStream in = new BufferedInputStream(Files.newInputStream(file), 1 << 16)) { byte[] b = new byte[1 << 16]; for (int n; (n = in.read(b)) > 0; ) crc.update(b, 0, n); }
                all.put(root.toPath().relativize(file).toString(), Files.size(file) + ":" + crc.getValue());
            }
        }
        return all;
    }
}
