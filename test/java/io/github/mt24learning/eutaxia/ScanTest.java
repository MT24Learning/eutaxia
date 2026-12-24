package io.github.mt24learning.eutaxia;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.*;

public final class ScanTest {
    static int failed;
    static void ok(String what, boolean passed, Object detail) { System.out.println((passed ? "PASS " : "FAIL ") + what + (passed ? "" : "  " + detail)); if (!passed) failed++; }

    static Scan scan(FakePhone phone) throws Exception { Scan s = new Scan(phone.root, phone, FakePhone.NOW); s.run(); s.findCopies(); s.sort(); return s; }

    public static void main(String[] args) throws Exception {
        File root = args.length > 0 ? new File(args[0]) : Files.createTempDirectory("phone").toFile();
        FakePhone phone = new FakePhone(root);
        Map<String, String> before = FakePhone.photograph(root);
        Scan scan = scan(phone);
        Map<String, String> found = new TreeMap<>();
        long sum = 0;
        for (Map.Entry<String, Scan.Group> g : scan.groups.entrySet()) { long own = 0; for (Scan.Item i : g.getValue().items) { found.put(i.path, g.getKey()); own += i.size; } sum += own; if (own != g.getValue().size) ok("total of " + g.getKey(), false, own); }
        for (Map.Entry<String, String> e : phone.expected.entrySet()) ok(e.getValue() + ": " + e.getKey(), e.getValue().equals(found.get(e.getKey())), "judged " + found.get(e.getKey()));
        found.keySet().removeAll(phone.expected.keySet());
        ok("nothing judged that was not expected", found.isEmpty(), found);
        ok("every byte is counted once", sum == scan.size && scan.files == before.size(), sum + " / " + scan.size + ", " + scan.files + " / " + before.size());
        for (Scan.Item i : scan.groups.get("copies").items) ok("the picture in the better place stays: " + i.path, i.note.equals(i.path.contains("2041") ? "DCIM/Camera/IMG_2041.jpg" : "Pictures/Mariage/IMG_8841.jpg"), i.note);

        // hold everything that may be deleted, and see what is left
        LocalDate today = LocalDate.of(2026, 12, 24);
        Held held = new Held(root);
        long size = 0; List<Scan.Item> all = new ArrayList<>();
        for (String id : Scan.SAFE) all.addAll(scan.groups.get(id).items);
        ok("all safe files can be moved", held.hold(all, today).isEmpty(), "");
        Map<String, String> after = FakePhone.photograph(root);
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> e : phone.expected.entrySet()) if (!Scan.SAFE.contains(e.getValue()) && new File(root, e.getKey()).exists() == false) missing.add(e.getKey());
        ok("only safe files moved", missing.isEmpty(), missing);
        ok("folders that apps expect are still there", new File(root, "Android/data/org.maps/cache").isDirectory() && new File(root, "DCIM/.thumbnails").isDirectory(), "");
        ok("the folder of the removed app is gone", !new File(root, "Android/data/com.old.game").exists(), "");
        ok("they leave in 30 days", LocalDate.of(2027, 1, 23).equals(held.until()), held.until());
        long safe = 0; for (String id : Scan.SAFE) safe += scan.groups.get(id).size;
        ok("held size is right", held.size() == safe, held.size() + " / " + safe);
        ok("held files are not scanned again", scan(phone).groups.get("installers").items.isEmpty(), "");

        // the same path a second time on the same day, then everything back
        File again = new File(root, "Download/anesis-1.0.apk");
        Files.write(again.toPath(), new byte[] {1, 2, 3});
        held.hold(Collections.singletonList(new Scan.Item(Scan.Item.Kind.FILE, "Download/anesis-1.0.apk", 3, 0)), today);
        ok("a second file with the same name does not replace the first", new File(root, "Eutaxia/Held until 2027-01-23 (2)/Download/anesis-1.0.apk").exists(), "");
        new Held(root).expire(LocalDate.of(2027, 1, 23));
        ok("still there on the last day", held.until() != null, "");
        held.bringBack();
        Map<String, String> back = FakePhone.photograph(root);
        ok("the second one came back under another name", back.remove("Download/anesis-1.0 (2).apk") != null || back.size() == before.size(), back.keySet());
        ok("every file is back in its place, unchanged", back.equals(before), diff(before, back));
        ok("no trace of Eutaxia's own folder", !new File(root, "Eutaxia").exists(), "");

        // bins keep their own list; expiry deletes for good, and only held files
        scan = scan(phone);
        held.hold(scan.groups.get("bins").items, today);
        ok("the bin's own list stays", new File(root, "Pictures/.trash/trash_database").exists() && !new File(root, "Pictures/.trash/IMG_9.jpg").exists(), "");
        new File(root, "Eutaxia/my own file.txt").createNewFile();
        held.expire(LocalDate.of(2027, 1, 24));
        ok("gone after 30 days", held.until() == null && held.size() == 0, held.until());
        ok("but not what someone else put there", new File(root, "Eutaxia/my own file.txt").exists(), "");
        after = FakePhone.photograph(root); after.remove("Eutaxia/my own file.txt"); after.remove("Download/anesis-1.0 (2).apk");
        Map<String, String> left = new TreeMap<>(before); left.keySet().removeIf(p -> p.contains(".trashed-") || p.equals("Pictures/.trash/IMG_9.jpg"));
        ok("nothing else was touched", after.equals(left), diff(left, after));

        wrongClocks(today);
        changedInBetween(today);
        String json = Report.of(scan, held, 128_000_000_000L, 18_000_000_000L, "null");
        ok("quotes in names are safe", Report.quote("a\"b\\c\n").equals("\"a\\\"b\\\\c\\u000a\""), Report.quote("a\"b\\c\n"));
        System.out.println(failed == 0 ? "\nall passed, report " + json.length() + " characters" : "\nfailed: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    static File fresh() throws Exception { return Files.createTempDirectory("phone").toFile(); }
    static File write(File root, String path, String text) throws Exception { File f = new File(root, path); f.getParentFile().mkdirs(); Files.write(f.toPath(), text.getBytes("UTF-8")); return f; }
    static Scan.Item item(File f, String path) { return new Scan.Item(Scan.Item.Kind.FILE, path, f.length(), f.lastModified()); }

    /** Held files outlive a clock that is wrong, but not for ever. */
    static void wrongClocks(LocalDate today) throws Exception {
        File root = fresh(); Held held = new Held(root);
        held.hold(Collections.singletonList(item(write(root, "a.txt", "a"), "a.txt")), LocalDate.of(2010, 1, 1));
        held.expire(today); ok("held while the clock said 2010: still there when it is right again", held.size() == 1 && held.until().equals(today.plusDays(30)), held.until());
        held.expire(today.plusDays(400)); ok("the second time it goes", held.size() == 0, held.until());
        held.hold(Collections.singletonList(item(write(root, "b.txt", "b"), "b.txt")), today);
        held.expire(today.plusYears(3)); held.expire(today); ok("a clock put forward for a day deletes nothing", held.size() == 1 && held.until().equals(today.plusDays(30)), held.until());
        held.bringBack(); ok("and it comes back", new File(root, "b.txt").exists(), "");
    }

    /** The list can be old: what is no longer as it was shown stays where it is. */
    static void changedInBetween(LocalDate today) throws Exception {
        File root = fresh(); byte[] big = new byte[1_100_000]; for (String p : new String[] {"DCIM/baby.jpg", "Download/baby.jpg", "DCIM/dog.jpg", "Download/dog.jpg"}) { new File(root, p).getParentFile().mkdirs(); big[7] = (byte) (p.contains("dog") ? 1 : 2); Files.write(new File(root, p).toPath(), big); }
        write(root, "Download/x.crdownload", "half").setLastModified(FakePhone.NOW - 9 * FakePhone.DAY); write(root, "Android/obb/com.back.game/main.obb", "level");
        final boolean[] back = {false}; Scan.Phone phone = new Scan.Phone() { public boolean hasApp(String id) { return back[0]; } public String appName(String id) { return id; } public boolean alreadyInstalled(File f) { return false; } public boolean playable(File f) { return true; } public void progress(int n) {} };
        Scan scan = new Scan(root, phone, FakePhone.NOW); scan.run(); scan.findCopies(); Held held = new Held(root);
        new File(root, "DCIM/baby.jpg").delete(); write(root, "Download/x.crdownload", "whole now"); back[0] = true;
        Scan.Taken copies = scan.take("copies", "//", held, phone, today); ok("the last copy stays, the other leaves", copies.stayed == 1 && new File(root, "Download/baby.jpg").exists() && !new File(root, "Download/dog.jpg").exists(), copies.moved);
        ok("a file that grew stays", scan.take("unfinished", "//", held, phone, today).stayed == 1 && new File(root, "Download/x.crdownload").exists(), "");
        ok("the folder of an app that came back stays", scan.take("leftovers", "//", held, phone, today).stayed == 1 && new File(root, "Android/obb/com.back.game/main.obb").exists(), "");
        new File(root, "Download").renameTo(new File(root, "old")); write(root, "Download", "a file where the folder was"); held.bringBack(); ok("comes back even when its folder is taken", held.stayed == 0 && new File(root, "Brought back by Eutaxia/dog.jpg").exists(), Arrays.toString(root.list()));
        String longName = String.join("", Collections.nCopies(124, "ش")) + ".pdf"; held.hold(Collections.singletonList(item(write(root, longName, "one"), longName)), today); write(root, longName, "two"); held.bringBack(); ok("a very long name that is taken again", held.stayed == 0 && root.list().length >= 5, Arrays.toString(root.list()));
    }

    static Set<String> diff(Map<String, String> a, Map<String, String> b) { Set<String> d = new TreeSet<>(); for (String k : a.keySet()) if (!a.get(k).equals(b.get(k))) d.add("-" + k); for (String k : b.keySet()) if (!a.containsKey(k)) d.add("+" + k); return d; }
}
