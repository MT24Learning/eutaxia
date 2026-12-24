package io.github.mt24learning.eutaxia;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Files on their way out. Nothing is deleted at once: it moves to a folder whose name says until when it
 * stays, "Eutaxia/Held until 2027-01-23", with its old place kept inside. So everything can be put back,
 * by Eutaxia or by hand, even after Eutaxia itself has been removed.
 */
final class Held {
    static final String FOLDER = "Eutaxia";
    static final int DAYS = 30;
    /** Later than this, a date is doubted: the clock of the phone may have been wrong. */
    private static final int DOUBT = 14;
    private static final String ONCE_MORE = ", once more";
    private static final Pattern NAME = Pattern.compile("Held until (\\d{4}-\\d\\d-\\d\\d)(" + ONCE_MORE + ")?( \\(\\d+\\))?");
    private static final String RETURNED = "Brought back by Eutaxia";

    private final File root, folder;

    Held(File root) {
        this.root = root;
        this.folder = new File(root, FOLDER);
    }

    /** Returns the paths that could not be moved. */
    List<String> hold(List<Scan.Item> items, LocalDate today) {
        List<String> stuck = new ArrayList<>();
        String day = "Held until " + today.plusDays(DAYS);
        for (Scan.Item item : items) {
            File source = new File(root, item.path);
            if (item.kind != Scan.Item.Kind.CONTENTS) {
                if (!move(source, day, item.path)) stuck.add(item.path);
                continue;
            }
            File[] content = source.listFiles();
            if (content == null) {
                stuck.add(item.path);
                continue;
            }
            for (File file : content) {
                if (file.getName().equals(".nomedia")) continue; // it does its work where it is
                if (item.bin && Scan.RECORD.matcher(file.getName()).matches()) continue; // the bin's own list
                if (!move(file, day, item.path + "/" + file.getName())) stuck.add(item.path + "/" + file.getName());
            }
        }
        return stuck;
    }

    private boolean move(File source, String day, String path) {
        File box = new File(folder, day), target = new File(box, path);
        for (int n = 2; target.exists(); n++) target = new File(box = new File(folder, day + " (" + n + ")"), path);
        box.mkdirs();
        try {
            new File(box, ".nomedia").createNewFile(); // keeps held pictures out of the gallery
        } catch (IOException notVital) {
            // the pictures would merely show up in the gallery
        }
        return carry(source, target);
    }

    /**
     * A rename is instant, but newer phones refuse it between the folders of apps (Android/media) and the
     * rest, as if those were two disks. Then the files are carried over one by one.
     */
    private static boolean carry(File source, File target) {
        target.getParentFile().mkdirs();
        if (source.renameTo(target)) return true;
        File[] content = Files.isSymbolicLink(source.toPath()) ? null : source.listFiles();
        if (content != null) {
            boolean all = true;
            for (File file : content) all &= carry(file, new File(target, file.getName()));
            source.delete(); // only works once it is empty
            return all;
        }
        // Copied under another name first, so that a phone that dies halfway leaves no broken file under the real one.
        Path half = target.toPath().resolveSibling(".eutaxia.part");
        try {
            Files.copy(source.toPath(), half, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            try (FileChannel written = FileChannel.open(half, StandardOpenOption.WRITE)) {
                written.force(true);
            }
            Files.move(half, target.toPath());
            if (source.delete()) return true;
            target.delete();
        } catch (IOException noRoomOrNoRight) {
            half.toFile().delete();
        }
        return false;
    }

    /** How many files the last bringBack() could not put anywhere. They stay held. */
    int stayed;

    /** Puts everything back where it was. Returns the places. */
    List<String> bringBack() {
        stayed = 0;
        List<String> places = new ArrayList<>();
        for (File day : days()) {
            bringBack(day, "", places);
            String[] rest = day.list();
            if (rest != null && rest.length == 1 && rest[0].equals(".nomedia")) new File(day, ".nomedia").delete();
            day.delete(); // only works once it is empty
        }
        leave();
        return places;
    }

    private void bringBack(File from, String path, List<String> places) {
        File[] content = from.listFiles();
        if (content == null) return;
        for (File file : content) {
            if (path.isEmpty() && file.getName().equals(".nomedia")) continue; // Eutaxia's own
            String place = path.isEmpty() ? file.getName() : path + "/" + file.getName();
            if (file.isDirectory()) {
                bringBack(file, place, places);
                file.delete(); // only works once it is empty
                continue;
            }
            File target = new File(root, place);
            for (int n = 2; target.exists(); n++) target = new File(root, numbered(place, n)); // never overwrite
            if (!carry(file, target)) { // something else stands where its folder was
                target = new File(new File(root, RETURNED), file.getName());
                for (int n = 2; target.exists(); n++) target = new File(new File(root, RETURNED), numbered(file.getName(), n));
                if (!carry(file, target)) {
                    target.getParentFile().delete(); // only works when it is empty
                    stayed++;
                    continue;
                }
            }
            places.add(root.toPath().relativize(target.toPath()).toString());
        }
    }

    private static String numbered(String place, int n) {
        int slash = place.lastIndexOf('/') + 1, dot = place.lastIndexOf('.');
        if (dot <= slash) dot = place.length();
        String name = place.substring(slash, dot), end = " (" + n + ")" + place.substring(dot);
        while (name.length() > 1 && (name + end).getBytes(StandardCharsets.UTF_8).length > 250) name = name.substring(0, name.offsetByCodePoints(name.length(), -1)); // no phone takes a longer one
        return place.substring(0, slash) + name + end;
    }

    void free() {
        for (File day : days()) delete(day);
        leave();
    }

    /**
     * Deletes what has waited its 30 days. A date that cannot be right, because the clock was wrong then or is wrong now,
     * deletes nothing: those files wait another 30 days.
     */
    void expire(LocalDate today) {
        for (File day : days()) {
            LocalDate until = dateOf(day);
            if (until.isAfter(today.plusDays(DAYS))) rename(day, today, "");
            else if (until.plusDays(DOUBT).isBefore(today) && !day.getName().contains(ONCE_MORE)) rename(day, today, ONCE_MORE);
            else if (until.isBefore(today)) delete(day);
        }
        leave();
    }

    private void rename(File day, LocalDate today, String mark) {
        String name = "Held until " + today.plusDays(DAYS) + mark;
        File target = new File(folder, name);
        for (int n = 2; target.exists(); n++) target = new File(folder, name + " (" + n + ")");
        day.renameTo(target);
    }

    long size() {
        long size = 0;
        for (File day : days()) size += sizeOf(day);
        return size;
    }

    /** The day on which the first of them leaves, or null. */
    LocalDate until() {
        LocalDate first = null;
        for (File day : days()) {
            if (first == null || dateOf(day).isBefore(first)) first = dateOf(day);
        }
        return first;
    }

    /** They leave on more than one day. */
    boolean several() {
        for (File day : days()) if (!dateOf(day).equals(until())) return true;
        return false;
    }

    private List<File> days() {
        List<File> days = new ArrayList<>();
        File[] content = folder.listFiles();
        if (content == null) return days;
        for (File day : content) {
            if (day.isDirectory() && dateOf(day) != null) days.add(day);
        }
        return days;
    }

    private static LocalDate dateOf(File day) {
        Matcher name = NAME.matcher(day.getName());
        if (!name.matches()) return null;
        try {
            return LocalDate.parse(name.group(1));
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }

    /** Leaves nothing of its own behind. A folder with anything else in it stays, because delete() refuses it. */
    private void leave() {
        if (!days().isEmpty()) return;
        String[] content = folder.list();
        if (content != null && content.length == 1 && content[0].equals(".nomedia")) new File(folder, ".nomedia").delete(); // left by version 1.0
        folder.delete();
    }

    private static void delete(File file) {
        File[] content = Files.isSymbolicLink(file.toPath()) ? null : file.listFiles(); // never through a link
        if (content != null) {
            for (File inside : content) delete(inside);
        }
        file.delete();
    }

    private static long sizeOf(File file) {
        File[] content = file.listFiles();
        if (content == null) return file.length();
        long size = 0;
        for (File inside : content) size += sizeOf(inside);
        return size;
    }
}
