package io.github.mt24learning.eutaxia;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** The findings as JSON, for the page. */
final class Report {
    private static final int LISTED = 2000; // the largest of each group; the page says how many more there are

    private Report() {}

    /** inside: what apps keep within themselves, as JSON made by the phone side. */
    static String of(Scan scan, Held held, long total, long free, String inside) {
        StringBuilder out = new StringBuilder();
        LocalDate until = held.until();
        out.append("{\"total\":").append(total).append(",\"free\":").append(free)
                .append(",\"seen\":").append(scan.size).append(",\"files\":").append(scan.files)
                .append(",\"held\":").append(held.size()).append(",\"until\":").append(quote(until == null ? "" : until.toString()))
                .append(",\"several\":").append(held.several()).append(",\"inside\":").append(inside).append(",\"groups\":{");
        String comma = "";
        for (Map.Entry<String, Scan.Group> entry : scan.groups.entrySet()) {
            Scan.Group group = entry.getValue();
            out.append(comma).append(quote(entry.getKey())).append(":{\"size\":").append(group.size)
                    .append(",\"count\":").append(group.items.size()).append(",\"items\":[");
            if (!Scan.KEEP.contains(entry.getKey())) list(out, group.items);
            out.append("]}");
            comma = ",";
        }
        return out.append("}}").toString();
    }

    private static void list(StringBuilder out, List<Scan.Item> items) {
        for (int i = 0; i < Math.min(items.size(), LISTED); i++) {
            Scan.Item item = items.get(i);
            out.append(i == 0 ? "" : ",").append("{\"path\":").append(quote(item.path)).append(",\"size\":").append(item.size)
                    .append(",\"time\":").append(item.time).append(",\"folder\":").append(item.kind != Scan.Item.Kind.FILE)
                    .append(",\"note\":").append(quote(item.note)).append('}');
        }
    }

    static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < ' ' || c == '\u2028' || c == '\u2029') out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }
}
