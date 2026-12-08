package io.github.tjkdev1.customquesting.text;

import java.util.List;

public sealed interface Block {
    List<Run> runs();

    record Paragraph(List<Run> runs) implements Block {
        public Paragraph {
            runs = List.copyOf(runs);
        }
    }

    record Bullet(List<Run> runs) implements Block {
        public Bullet {
            runs = List.copyOf(runs);
        }
    }

    record Numbered(int number, List<Run> runs) implements Block {
        public Numbered {
            runs = List.copyOf(runs);
        }
    }
}
