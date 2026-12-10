package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.DataResult;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// The first error in a failed decode, or a problem QuestIndex found linking the book. path is a JSON pointer such as
// /tasks/2/item/tag. The translation takes the file id, the path and value.
public record DecodeError(String path, Reason reason, String value) {
    // A field name or list index, as Fields and the list codecs prefix them.
    private static final Pattern SEGMENT = Pattern.compile("([a-z0-9_]+): ");

    public static DecodeError of(DataResult.Error<?> error) {
        String message = error.message();
        Matcher segment = SEGMENT.matcher(message);
        StringBuilder path = new StringBuilder();
        int at = 0;
        while (segment.region(at, message.length()).lookingAt()) {
            path.append('/').append(segment.group(1));
            at = segment.end();
        }
        String leaf = message.substring(at);
        // DFU joins the errors of a record's fields with "; ".
        int end = leaf.indexOf("; ");
        String first = end < 0 ? leaf : leaf.substring(0, end);
        for (Reason reason : Reason.values()) {
            if (reason != Reason.INVALID_VALUE && reason.matches(first)) {
                return new DecodeError(path.toString(), reason, first.substring(reason.lead.length()));
            }
        }
        return new DecodeError(path.toString(), Reason.INVALID_VALUE, first);
    }

    public String translationKey() {
        return "customquesting.error." + reason.name().toLowerCase(Locale.ROOT);
    }

    public enum Reason {
        MISSING_FIELD("missing"),
        UNKNOWN_TYPE("unknown type "),
        DUPLICATE_ID("duplicate id "),
        NEWER_FORMAT("newer format "),
        EXPERIMENTAL_TYPE("experimental type "),
        EXPERIMENTAL_FIELD("experimental field "),
        // Found by QuestIndex after decoding, never in a codec message.
        UNKNOWN_CHAPTER("unknown chapter "),
        UNKNOWN_DEPENDENCY("unknown dependency "),
        SKIPPED_DEPENDENCY("skipped dependency "),
        DEPENDENCY_CYCLE("dependency cycle "),
        OTHER_BOOK("other book "),
        EXTRA_BOOK("extra book "),
        // Found by BookSync: a chapter's public part is longer than a payload can hold.
        CHAPTER_TOO_LARGE("chapter too large "),
        // Any other error, such as a wrong type from DFU's codecs.
        INVALID_VALUE("");

        private final String lead;

        Reason(String lead) {
            this.lead = lead;
        }

        // A lead without a trailing space is the whole message, so an id that starts with it doesn't match.
        private boolean matches(String message) {
            return lead.endsWith(" ") ? message.startsWith(lead) : message.equals(lead);
        }

        String message(String value) {
            return lead + value;
        }
    }
}
