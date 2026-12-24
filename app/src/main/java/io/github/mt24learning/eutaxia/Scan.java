package io.github.mt24learning.eutaxia;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Looks at every file once and says what it is. The rule behind all rules: a file is only called safe
 * to delete when something about it proves that. Whatever is not recognised is called unknown and left alone.
 * There is nothing of Android in this class, so it can be tested on any computer.
 */
final class Scan {
    /** What only the phone can answer. */
    interface Phone {
        boolean hasApp(String id);

        String appName(String id);

        /** The app inside this installer is on the phone, in the same version or a newer one. */
        boolean alreadyInstalled(File installer);

        /** Something can be heard or seen in it. */
        boolean playable(File media);

        void progress(int files);
    }

    static final class Item {
        /** FOLDER is moved whole. CONTENTS leaves the folder itself in place, because an app expects it there. */
        enum Kind { FILE, FOLDER, CONTENTS }

        final Kind kind;
        final String path; // from the top of the phone's storage
        final long size, time;
        String note = ""; // the app it belongs to, or the copy that stays
        boolean bin; // a recycle bin, whose own list must stay

        Item(Kind kind, String path, long size, long time) {
            this.kind = kind;
            this.path = path;
            this.size = size;
            this.time = time;
        }
    }

    static final class Group {
        final List<Item> items = new ArrayList<>();
        long size;

        void add(Item item) {
            items.add(item);
            size += item.size;
        }

        void remove(Item item) {
            if (items.remove(item)) size -= item.size;
        }
    }

    static final List<String> SAFE = Arrays.asList("installers", "leftovers", "previews", "temporary", "unfinished", "empty", "logs");
    static final List<String> CALL = Arrays.asList("big", "whatsapp", "copies", "newInstallers", "oldFolders", "downloads", "screenshots", "bins");
    static final List<String> KEEP = Arrays.asList("personal", "chats", "records", "inUse", "markers", "unknown");

    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final long BIG = 200_000_000L;
    private static final long COMPARED = 1_000_000L; // smaller copies are not worth anyone's time

    private static final Set<String> PICTURES = set("jpg jpeg png gif webp heic heif bmp dng raw avif");
    private static final Set<String> VIDEOS = set("mp4 mkv 3gp mov avi webm m4v flv wmv mpg mpeg");
    private static final Set<String> SOUNDS = set("mp3 m4a aac ogg opus wav flac amr wma aiff mid");
    private static final Set<String> PAPERS = set("pdf doc docx xls xlsx ppt pptx odt ods odp txt rtf csv md epub mobi azw azw3 fb2 cbz cbr "
            + "html htm svg psd ai vcf ics lrc srt sub ass kml gpx zip rar 7z tar gz");
    /** The kinds every phone can open, so "cannot be opened" proves that they are empty. */
    private static final Set<String> CHECKED = set("mp3 m4a aac ogg opus wav flac amr mp4 3gp mkv webm jpg jpeg png gif webp bmp");
    /** Kinds that only an app can use. In the folder of a removed app they are good for nothing. */
    private static final Set<String> APP_PARTS = set("obb pak unity3d assetbundle bundle assets ress resource so dex odex vdex art exo cnt tmp temp log cache 0 1");
    private static final Set<String> UNFINISHED = set("crdownload part partial opdownload ytdl aria2 fdmdownload filepart tmp");
    private static final Set<String> BUNDLES = set("xapk apks apkm");
    private static final Set<String> PREVIEWS = set(".thumbnails thumbnail_cache");
    private static final Set<String> BINS = set(".trash .trashes .globaltrash .recycle .recyclebin $recycle.bin");

    /** Here people keep what is theirs: nothing in these folders is judged by an ending such as .tmp or .log. */
    private static final Set<String> OWN_PLACES = set("dcim documents pictures movies music recordings audiobooks");

    private static final Pattern CACHE = Pattern.compile("(.*[^a-z])?cache");
    static final Pattern RECORD = Pattern.compile("(.*\\.(db|db3|sqlite|sqlite3|realm)|(.*[._-])?database|.*_db)(-(wal|shm|journal))?");
    private static final Pattern WHATSAPP = Pattern.compile("(.*/)?WhatsApp( Business)?/.*");
    private static final Pattern WHATSAPP_RECEIVED = Pattern.compile(
            "(.*/)?WhatsApp( Business)?/Media/WhatsApp (Business )?(Video|Images|Animated Gifs|Audio|Voice Notes|Video Notes)/.*");

    private final Path root;
    private final Phone phone;
    private final long now;
    final Map<String, Group> groups = new LinkedHashMap<>();
    /** Bytes in Android/data/(app)/cache, which Android also counts as the cache of that app. */
    final Map<String, Long> cacheOutside = new HashMap<>();
    int files;
    long size;

    Scan(File root, Phone phone, long now) {
        this.root = root.toPath();
        this.phone = phone;
        this.now = now;
        for (List<String> kind : Arrays.asList(SAFE, CALL, KEEP)) {
            for (String id : kind) groups.put(id, new Group());
        }
    }

    void run() throws IOException {
        Files.walkFileTree(root, new Visitor() {
            @Override
            public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes about) throws IOException {
                if (folder.equals(root)) return FileVisitResult.CONTINUE;
                return lookAtFolder(folder, pathOf(folder)) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes about) {
                if (!about.isRegularFile()) return FileVisitResult.CONTINUE;
                count(1, about.size());
                Item item = new Item(Item.Kind.FILE, pathOf(file), about.size(), about.lastModifiedTime().toMillis());
                groups.get(judge(item, file.toFile())).add(item);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** One file or folder that cannot be read must not stop the rest. */
    private abstract static class Visitor extends SimpleFileVisitor<Path> {
        @Override
        public FileVisitResult visitFileFailed(Path file, IOException problem) {
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path folder, IOException problem) {
            return FileVisitResult.CONTINUE;
        }
    }

    private String pathOf(Path file) {
        return root.relativize(file).toString();
    }

    private void count(int more, long bytes) {
        size += bytes;
        files += more;
        if (files / 500 != (files - more) / 500) phone.progress(files);
    }

    /** Returns true when the folder is judged as a whole. */
    private boolean lookAtFolder(Path folder, String path) throws IOException {
        if (path.equals(Held.FOLDER)) return true; // on its way out already
        String[] steps = path.split("/");
        String name = steps[steps.length - 1].toLowerCase(Locale.ROOT);
        boolean ofApps = steps.length >= 3 && steps[0].equals("Android") && (steps[1].equals("data") || steps[1].equals("obb") || steps[1].equals("media"));
        if (ofApps && steps.length == 3 && steps[2].contains(".") && !phone.hasApp(steps[2])) {
            Content content = measure(folder);
            if (content.size > 0) {
                count(content.files, content.size);
                Item item = new Item(Item.Kind.FOLDER, path, content.size, content.newest);
                groups.get(content.chats ? "chats" : content.onlyAppParts ? "leftovers" : "oldFolders").add(item);
            }
            return true;
        }
        if (ofApps && !steps[1].equals("media")) {
            if (steps.length != 4 || !steps[1].equals("data") || !name.equals("cache")) return false;
            Item item = whole(measure(folder), path, "temporary");
            if (item != null) {
                item.note = phone.appName(steps[2]);
                cacheOutside.put(steps[2], item.size);
            }
            return true;
        }
        if (PREVIEWS.contains(name)) {
            whole(measure(folder), path, "previews");
            return true;
        }
        if (BINS.contains(name)) {
            Content content = measure(folder);
            for (Item own : content.records) { // the bin's own list stays, and is not offered
                content.files--;
                content.size -= own.size;
                count(1, own.size);
                groups.get("records").add(own);
            }
            Item item = whole(content, path, "bins");
            if (item != null) item.bin = true;
            return true;
        }
        if (CACHE.matcher(name).matches()) {
            // The name alone proves nothing: people hide photos in a folder called cache. Then every file is looked at by itself.
            Content content = measure(folder);
            if (content.personal || content.chats) return false;
            whole(content, path, "temporary");
            return true;
        }
        return false;
    }

    private Item whole(Content content, String path, String group) {
        count(content.files, content.size);
        if (content.size == 0) return null;
        Item item = new Item(Item.Kind.CONTENTS, path, content.size, content.newest);
        groups.get(group).add(item);
        return item;
    }

    private static final class Content {
        final List<Item> records = new ArrayList<>();
        int files;
        long size, newest;
        boolean personal, chats, onlyAppParts = true;
    }

    private Content measure(Path folder) throws IOException {
        final Content content = new Content();
        Files.walkFileTree(folder, new Visitor() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes about) {
                if (!about.isRegularFile()) return FileVisitResult.CONTINUE;
                long time = about.lastModifiedTime().toMillis();
                content.files++;
                content.size += about.size();
                content.newest = Math.max(content.newest, time);
                String path = pathOf(file), name = file.getFileName().toString().toLowerCase(Locale.ROOT), type = typeOf(name);
                if (ofPeople(type)) content.personal = true;
                if (ofChats(path, name, type)) content.chats = true;
                if (RECORD.matcher(name).matches()) content.records.add(new Item(Item.Kind.FILE, path, about.size(), time));
                if (!APP_PARTS.contains(type) && !name.equals(".nomedia") && !path.toLowerCase(Locale.ROOT).contains("/cache/")) content.onlyAppParts = false;
                return FileVisitResult.CONTINUE;
            }
        });
        return content;
    }

    private static boolean ofPeople(String type) {
        return PICTURES.contains(type) || VIDEOS.contains(type) || SOUNDS.contains(type) || PAPERS.contains(type);
    }

    /** What a messenger needs to give the chats back, whatever its folder is called. */
    private static boolean ofChats(String path, String name, String type) {
        return name.contains(".crypt") || type.equals("backup") || (path.contains("/Databases/") || path.contains("/Backups/")) && !ofPeople(type);
    }

    private String judge(Item item, File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        String type = typeOf(name);
        long age = now - item.time;
        boolean ofApps = item.path.startsWith("Android/data/") || item.path.startsWith("Android/obb/");

        if (name.equals(".nomedia")) return "markers";
        if (name.startsWith(".trashed-")) return "bins"; // Android's own recycle bin
        if (ofApps) return "inUse";
        if (type.equals("apk")) {
            if (!phone.alreadyInstalled(file)) return "newInstallers";
            return "installers";
        }
        if (BUNDLES.contains(type)) return "newInstallers";

        boolean whatsapp = WHATSAPP.matcher(item.path).matches();
        if (ofChats(item.path, name, type) || whatsapp && item.path.contains("/Backups/")) return "chats";
        if (RECORD.matcher(name).matches()) return "records";
        boolean ownPlace = OWN_PLACES.contains(item.path.split("/")[0].toLowerCase(Locale.ROOT));
        if (UNFINISHED.contains(type) && age > 3 * DAY && !ownPlace) return "unfinished";
        if (type.equals("log") && age > 7 * DAY && !ownPlace) return "logs";
        if (whatsapp) {
            if (WHATSAPP_RECEIVED.matcher(item.path).matches()) return age > 365 * DAY ? "whatsapp" : "personal";
            return ofPeople(type) && item.path.contains(" Documents/") ? "personal" : "inUse"; // a diploma that came by WhatsApp may be the only one
        }
        if (item.size < 10_000 && CHECKED.contains(type) && !phone.playable(file)) return "empty";
        if (item.size >= BIG) return ofPeople(type) || type.equals("iso") ? "big" : "unknown";
        if (item.path.contains("/Screenshots/") && age > 365 * DAY) return "screenshots";
        if (item.path.startsWith("Download/") && item.path.indexOf('/', 9) < 0 && age > 180 * DAY) return "downloads";
        if (ofPeople(type)) return "personal";
        if (item.path.startsWith("Android/media/")) return "inUse";
        return "unknown";
    }

    // ---------- Letting go ----------

    /** What came of a choice: the places that are empty now, and how many of the chosen ones stayed. */
    static final class Taken {
        final List<String> moved = new ArrayList<>();
        int stayed;
    }

    /**
     * Moves what the person chose to the holding folder. The list they chose from may be old, so whatever is no longer
     * as it was shown stays: it may be the last copy by now, or belong to an app that came back.
     * which: paths with "//" between them, or "//" alone for the whole group.
     */
    Taken take(String id, String which, Held held, Phone phoneNow, LocalDate today) {
        Group group = groups.get(id);
        Set<String> paths = new HashSet<>(Arrays.asList(which.split("//")));
        Taken taken = new Taken();
        List<Item> chosen = new ArrayList<>();
        for (Item item : new ArrayList<>(group.items)) {
            if (!which.equals("//") && !paths.contains(item.path)) continue;
            if (!Files.exists(root.resolve(item.path), LinkOption.NOFOLLOW_LINKS)) group.remove(item); // gone already
            else if (asShown(id, item, phoneNow)) chosen.add(item);
            else taken.stayed++;
        }
        List<String> stuck = held.hold(chosen, today);
        for (Item item : chosen) {
            boolean stays = false;
            for (String path : stuck) stays |= path.equals(item.path) || path.startsWith(item.path + "/");
            if (stays) {
                taken.stayed++;
                continue;
            }
            group.remove(item);
            taken.moved.add(item.path);
        }
        return taken;
    }

    private boolean asShown(String id, Item item, Phone phoneNow) {
        Path place = root.resolve(item.path);
        try {
            if (item.kind == Item.Kind.FILE) {
                if (Files.size(place) != item.size || Files.getLastModifiedTime(place).toMillis() != item.time) return false;
                Path stays = root.resolve(item.note);
                return !id.equals("copies") || Files.isRegularFile(stays) && Files.size(stays) == item.size;
            }
            Content content = measure(place);
            if (item.kind == Item.Kind.FOLDER) return !phoneNow.hasApp(place.getFileName().toString()) && content.size == item.size && content.newest == item.time;
            return !id.equals("temporary") || item.path.startsWith("Android/data/") || !content.personal && !content.chats;
        } catch (IOException unreadable) {
            return false;
        }
    }

    // ---------- Exact copies ----------

    /** Finds files whose every byte is the same. One of them always stays, and is not offered anywhere else. */
    void findCopies() {
        Map<Long, List<Item>> sameSize = new HashMap<>();
        final Map<Item, String> home = new HashMap<>();
        for (String id : Arrays.asList("personal", "big", "whatsapp", "downloads", "screenshots")) {
            for (Item item : groups.get(id).items) {
                if (item.size < COMPARED) continue;
                home.put(item, id);
                put(sameSize, item.size, item);
            }
        }
        for (List<Item> alike : sameSize.values()) {
            if (alike.size() < 2) continue;
            for (List<Item> starts : byContent(alike, 64 * 1024).values()) {
                if (starts.size() < 2) continue;
                for (List<Item> copies : byContent(starts, Long.MAX_VALUE).values()) {
                    if (copies.size() < 2) continue;
                    Collections.sort(copies, BEST_PLACE_FIRST);
                    Item stays = copies.remove(0);
                    groups.get(home.get(stays)).remove(stays);
                    groups.get("personal").add(stays);
                    for (Item copy : copies) {
                        groups.get(home.get(copy)).remove(copy);
                        copy.note = stays.path;
                        groups.get("copies").add(copy);
                    }
                }
            }
        }
    }

    /** The camera's own file stays rather than a copy in Download, WhatsApp, or a place that people cannot see; then the older one. */
    private static final Comparator<Item> BEST_PLACE_FIRST = new Comparator<Item>() {
        @Override
        public int compare(Item a, Item b) {
            int place = Integer.compare(place(a.path), place(b.path));
            if (place != 0) return place;
            int time = Long.compare(a.time, b.time);
            return time != 0 ? time : a.path.compareTo(b.path);
        }

        private int place(String path) {
            if (path.startsWith("Android/") && !WHATSAPP.matcher(path).matches() || path.startsWith(".") || path.contains("/.")) return 4;
            if (path.startsWith("DCIM/")) return 0;
            if (WHATSAPP.matcher(path).matches()) return 3;
            return path.startsWith("Download/") ? 2 : 1;
        }
    };

    private Map<String, List<Item>> byContent(List<Item> items, long limit) {
        Map<String, List<Item>> found = new HashMap<>();
        for (Item item : items) {
            try {
                put(found, fingerprint(root.resolve(item.path).toFile(), limit), item);
            } catch (IOException unreadable) {
                // without having read it, nothing can be said about it
            }
        }
        return found;
    }

    private static String fingerprint(File file, long limit) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[256 * 1024];
            for (long left = limit; left > 0; ) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (read < 0) break;
                digest.update(buffer, 0, read);
                left -= read;
            }
            return Arrays.toString(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { // every Android has SHA-256
            throw new IOException(impossible);
        }
    }

    // ---------- Small helpers ----------

    void sort() {
        for (Group group : groups.values()) {
            Collections.sort(group.items, new Comparator<Item>() {
                @Override
                public int compare(Item a, Item b) {
                    return Long.compare(b.size, a.size);
                }
            });
        }
    }

    private static <K> void put(Map<K, List<Item>> map, K key, Item item) {
        List<Item> list = map.get(key);
        if (list == null) map.put(key, list = new ArrayList<>());
        list.add(item);
    }

    private static String typeOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot + 1) : "";
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }
}
