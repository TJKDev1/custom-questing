package io.github.tjkdev1.customquesting.reward;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;

class CommandRewardTest {
    private static DataResult<CommandReward> decode(String json) {
        return CommandReward.TYPE.codec().codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    @Test
    void readsTheCommand() {
        assertEquals(
                new CommandReward("give @s minecraft:torch 32"),
                decode("{\"command\": \"give @s minecraft:torch 32\"}").getOrThrow());
    }

    @Test
    void rejectsAnEmptyCommand() {
        assertTrue(decode("{\"command\": \"\"}").isError());
    }

    @Test
    void emptyCommandErrorSaysSo() {
        assertTrue(decode("{\"command\": \"\"}").error().orElseThrow().message().contains("The command is empty"));
    }

    @Test
    void failuresAreLoggedAtWarnAndSuccessIsDropped() {
        CommandReward.FailureLog log = new CommandReward.FailureLog(
                ResourceLocation.fromNamespaceAndPath("examplepack", "start/mining"), "op @s");
        List<String> warnings = new ArrayList<>();
        Logger logger = (Logger) LogManager.getLogger(CommandReward.class);
        Appender appender = new AbstractAppender("test", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLevel().equals(Level.WARN)) {
                    warnings.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            log.sendSystemMessage(Component.literal("Unknown or incomplete command"));
        } finally {
            logger.removeAppender(appender);
        }
        assertEquals(
                List.of(
                        "A command reward of quest examplepack:start/mining failed: /op @s: Unknown or incomplete command"),
                warnings);
        assertTrue(log.acceptsFailure());
        assertFalse(log.acceptsSuccess());
        assertFalse(log.shouldInformAdmins());
    }
}
