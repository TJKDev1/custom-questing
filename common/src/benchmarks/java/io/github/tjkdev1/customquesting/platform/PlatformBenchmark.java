package io.github.tjkdev1.customquesting.platform;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Warmup;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
public class PlatformBenchmark {
    @Benchmark
    public String loaderName() {
        return Platform.CURRENT.loaderName();
    }

    public static final class BenchmarkPlatform implements Platform {
        @Override
        public String loaderName() {
            return "Benchmark";
        }

        @Override
        public Map<String, String> modVersions() {
            return Map.of();
        }

        @Override
        public int compareVersions(String first, String second) {
            return first.compareTo(second);
        }

        @Override
        public String modVersion() {
            return "benchmark";
        }

        @Override
        public boolean isFakePlayer(ServerPlayer player) {
            return false;
        }

        @Override
        public <T extends CustomPacketPayload> void registerServerBound(
                CustomPacketPayload.Type<T> type,
                StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                BiConsumer<T, ServerPlayer> handler) {
            throw new IllegalStateException("Benchmarks don't register payloads");
        }

        @Override
        public <T extends CustomPacketPayload> void registerClientBound(
                CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
            throw new IllegalStateException("Benchmarks don't register payloads");
        }
    }
}
