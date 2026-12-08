package io.github.tjkdev1.customquesting.text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

// The quest text grammar in docs/FORMAT.md#markup. Input the grammar doesn't match stays literal text, so parsing
// never fails.
public final class Markup {
    // Any 9 digits fit in an int, so Integer.parseInt can't overflow.
    private static final int MAX_NUMBER_DIGITS = 9;

    private Markup() {}

    public static List<Block> parse(String text) {
        var blocks = new ArrayList<Block>();
        var body = new StringBuilder();
        @Nullable Function<List<Run>, Block> open = null;
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            int digits = leadingDigits(line);
            if (isBlank(line)) {
                close(open, body, blocks);
                open = null;
            } else if (line.startsWith("- ")) {
                close(open, body, blocks);
                open = Block.Bullet::new;
                body.append(line, 2, line.length());
            } else if (digits > 0 && digits <= MAX_NUMBER_DIGITS && line.startsWith(". ", digits)) {
                close(open, body, blocks);
                int number = Integer.parseInt(line.substring(0, digits));
                open = runs -> new Block.Numbered(number, runs);
                body.append(line, digits + 2, line.length());
            } else {
                if (open == null) {
                    open = Block.Paragraph::new;
                } else {
                    body.append('\n');
                }
                body.append(line);
            }
        }
        close(open, body, blocks);
        return List.copyOf(blocks);
    }

    private static void close(@Nullable Function<List<Run>, Block> open, StringBuilder body, List<Block> blocks) {
        if (open != null) {
            blocks.add(open.apply(new Inline(body.toString()).parse()));
            body.setLength(0);
        }
    }

    private static boolean isBlank(String line) {
        return line.chars().allMatch(c -> c == ' ' || c == '\t');
    }

    private static int leadingDigits(String line) {
        int digits = 0;
        while (digits < line.length() && isDigit(line.charAt(digits))) {
            digits++;
        }
        return digits;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n';
    }

    private static boolean isNameChar(char c) {
        return (c >= 'a' && c <= 'z') || isDigit(c) || c == '_';
    }

    private static boolean isValueChar(char c) {
        return !isWhitespace(c) && c != '<' && c != '>';
    }

    private sealed interface Token {}

    private record Chars(String text) implements Token {}

    private record TagToken(TextTag tag, String source) implements Token {}

    private record Newline() implements Token {}

    private enum Role {
        LITERAL,
        OPEN,
        CLOSE
    }

    private static final class Delimiter implements Token {
        private final int run;
        private boolean bold;
        private Role role = Role.LITERAL;

        private Delimiter(int run, boolean bold) {
            this.run = run;
            this.bold = bold;
        }
    }

    // One block's text, after its list marker. Emphasis is matched while scanning: a delimiter that can close takes
    // the innermost open delimiter of its kind, and delimiters opened after that one stay literal.
    private static final class Inline {
        private final String text;
        private final List<Token> tokens = new ArrayList<>();
        private final List<Delimiter> openers = new ArrayList<>();
        private final StringBuilder chars = new StringBuilder();
        private final List<Run> runs = new ArrayList<>();
        private final StringBuilder pending = new StringBuilder();
        private boolean pendingBold;
        private boolean pendingItalic;

        private Inline(String text) {
            this.text = text;
        }

        private List<Run> parse() {
            scan();
            return emit();
        }

        private void scan() {
            int length = text.length();
            int i = 0;
            while (i < length) {
                char c = text.charAt(i);
                if (c == '\\' && i + 1 < length && "*<\\".indexOf(text.charAt(i + 1)) >= 0) {
                    chars.append(text.charAt(i + 1));
                    i += 2;
                } else if (c == '\n') {
                    add(new Newline());
                    i++;
                } else if (c == '<') {
                    i = tag(i);
                } else if (c == '*') {
                    i = stars(i);
                } else {
                    chars.append(c);
                    i++;
                }
            }
            flushChars();
        }

        private int stars(int start) {
            int end = start;
            while (end < text.length() && text.charAt(end) == '*') {
                end++;
            }
            int count = end - start;
            boolean canOpen = end < text.length() && !isWhitespace(text.charAt(end));
            boolean canClose = start > 0 && !isWhitespace(text.charAt(start - 1));
            if (count > 3 || (!canOpen && !canClose)) {
                chars.append(text, start, end);
            } else if (count == 3) {
                // Three closing stars end the inner emphasis first, so the pair nests whichever kind was opened inside.
                boolean italicFirst = !openers.isEmpty() && !openers.getLast().bold;
                delimiter(start, !italicFirst, canOpen, canClose);
                delimiter(start, italicFirst, canOpen, canClose);
            } else {
                delimiter(start, count == 2, canOpen, canClose);
            }
            return end;
        }

        private void delimiter(int run, boolean bold, boolean canOpen, boolean canClose) {
            var delimiter = new Delimiter(run, bold);
            add(delimiter);
            int opener = canClose ? innermostOpener(bold) : -1;
            if (opener >= 0 && opener == openers.size() - 2 && openers.get(opener).run == openers.getLast().run) {
                // Three opening stars opened both kinds at once, so either can be the inner one: swap them to close the
                // top.
                openers.get(opener).bold = !bold;
                openers.getLast().bold = bold;
                opener++;
            }
            if (opener >= 0) {
                openers.get(opener).role = Role.OPEN;
                delimiter.role = Role.CLOSE;
                openers.subList(opener, openers.size()).clear();
            } else if (canOpen) {
                openers.add(delimiter);
            }
        }

        private int innermostOpener(boolean bold) {
            for (int i = openers.size() - 1; i >= 0; i--) {
                if (openers.get(i).bold == bold) {
                    return i;
                }
            }
            return -1;
        }

        // Returns the index after the tag, or after the '<' if the grammar doesn't match a tag here.
        private int tag(int start) {
            int length = text.length();
            int i = start + 1;
            while (i < length && isNameChar(text.charAt(i))) {
                i++;
            }
            if (i == start + 1 || i == length || text.charAt(i) != ':') {
                return literalBracket(start);
            }
            String name = text.substring(start + 1, i);
            int payloadStart = ++i;
            while (i < length && isValueChar(text.charAt(i))) {
                i++;
            }
            if (i == payloadStart) {
                return literalBracket(start);
            }
            String payload = text.substring(payloadStart, i);
            var attributes = new LinkedHashMap<String, String>();
            while (i < length && text.charAt(i) == ' ') {
                while (i < length && text.charAt(i) == ' ') {
                    i++;
                }
                int keyStart = i;
                while (i < length && isNameChar(text.charAt(i))) {
                    i++;
                }
                if (i == keyStart || i == length || text.charAt(i) != '=') {
                    return literalBracket(start);
                }
                String key = text.substring(keyStart, i);
                int valueStart = ++i;
                while (i < length && isValueChar(text.charAt(i))) {
                    i++;
                }
                if (i == valueStart || attributes.put(key, text.substring(valueStart, i)) != null) {
                    return literalBracket(start);
                }
            }
            if (i == length || text.charAt(i) != '>') {
                return literalBracket(start);
            }
            String source = text.substring(start, i + 1);
            resolve(name, payload, attributes, source);
            return i + 1;
        }

        private void resolve(String name, String payload, Map<String, String> attributes, String source) {
            Optional<TextTag> tag = TextTags.read(name, payload, attributes);
            if (tag.isPresent()) {
                add(new TagToken(tag.get(), source));
            } else {
                chars.append(source);
            }
        }

        private int literalBracket(int start) {
            chars.append('<');
            return start + 1;
        }

        private void add(Token token) {
            flushChars();
            tokens.add(token);
        }

        private void flushChars() {
            if (!chars.isEmpty()) {
                tokens.add(new Chars(chars.toString()));
                chars.setLength(0);
            }
        }

        private List<Run> emit() {
            int bold = 0;
            int italic = 0;
            for (Token token : tokens) {
                switch (token) {
                    case Chars text -> append(text.text(), bold > 0, italic > 0);
                    case Delimiter delimiter -> {
                        int change = switch (delimiter.role) {
                            case LITERAL -> 0;
                            case OPEN -> 1;
                            case CLOSE -> -1;
                        };
                        if (change == 0) {
                            append(delimiter.bold ? "**" : "*", bold > 0, italic > 0);
                        } else if (delimiter.bold) {
                            bold += change;
                        } else {
                            italic += change;
                        }
                    }
                    case TagToken tag -> {
                        flushPending();
                        runs.add(new Run.Tag(tag.tag(), tag.source(), bold > 0, italic > 0));
                    }
                    case Newline newline -> {
                        flushPending();
                        runs.add(new Run.LineBreak());
                    }
                }
            }
            flushPending();
            return runs;
        }

        private void append(String text, boolean bold, boolean italic) {
            if (bold != pendingBold || italic != pendingItalic) {
                flushPending();
                pendingBold = bold;
                pendingItalic = italic;
            }
            pending.append(text);
        }

        private void flushPending() {
            if (!pending.isEmpty()) {
                runs.add(new Run.Text(pending.toString(), pendingBold, pendingItalic));
                pending.setLength(0);
            }
        }
    }
}
