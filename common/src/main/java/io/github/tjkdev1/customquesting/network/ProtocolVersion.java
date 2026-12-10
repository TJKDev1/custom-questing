package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// Sent both ways during the configuration phase. Its id and layout never change, so any two versions of the mod can
// compare protocols and name each other's version.
public record ProtocolVersion(int protocol, String modVersion) implements CustomPacketPayload {
    // Raise it whenever a payload is added or removed or changes its layout.
    public static final int PROTOCOL = 5;

    public static final Type<ProtocolVersion> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "protocol_version"));

    // Mod versions such as 1.4.0+1.21.1-neoforge are short. Without a limit a client could make the server decode a
    // 32,767-character string.
    private static final int MAX_MOD_VERSION_LENGTH = 256;

    // The server logs the client's version in the refusal, so line breaks and formatting codes are refused.
    private static final Pattern MOD_VERSION = Pattern.compile("[0-9A-Za-z.+_-]+");

    public static final StreamCodec<FriendlyByteBuf, ProtocolVersion> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            ProtocolVersion::protocol,
            ByteBufCodecs.stringUtf8(MAX_MOD_VERSION_LENGTH).map(ProtocolVersion::checkModVersion, version -> version),
            ProtocolVersion::modVersion,
            ProtocolVersion::new);

    private static String checkModVersion(String modVersion) {
        if (!MOD_VERSION.matcher(modVersion).matches()) {
            throw new IllegalArgumentException("Mod version has characters other than letters, digits and .+_-");
        }
        return modVersion;
    }

    public static ProtocolVersion current() {
        return new ProtocolVersion(PROTOCOL, Platform.CURRENT.modVersion());
    }

    // Called on the client's version: why the server refuses it, or empty if it may join.
    public Optional<Component> refusal(ProtocolVersion server) {
        if (protocol == server.protocol) {
            return Optional.empty();
        }
        return Optional.of(message("customquesting.error.protocol_mismatch", server.modVersion, modVersion));
    }

    public static Component missingModRefusal(String serverModVersion) {
        return message("customquesting.error.mod_missing", serverModVersion);
    }

    public static Component unaskedRefusal() {
        return message("customquesting.error.protocol_unasked");
    }

    // A client without the mod, or with a version that lacks the key, shows the server's own text.
    private static Component message(String key, String... modVersions) {
        return Component.translatableWithFallback(
                key, Language.getInstance().getOrDefault(key), (Object[]) modVersions);
    }

    @Override
    public Type<ProtocolVersion> type() {
        return TYPE;
    }
}
