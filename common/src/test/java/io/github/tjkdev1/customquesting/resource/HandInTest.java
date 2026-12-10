package io.github.tjkdev1.customquesting.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class HandInTest {
    // A store holding a number of something. Each extract call is recorded, simulated or not.
    private static final class TestStore implements HandIn.Source {
        long held;
        int simulations;
        int commits;

        TestStore(long held) {
            this.held = held;
        }

        @Override
        public long extract(long amount, boolean simulate) {
            long taken = Math.min(amount, held);
            if (simulate) {
                simulations++;
            } else {
                commits++;
                held -= taken;
            }
            return taken;
        }
    }

    @Test
    void takesFromTheStoresInOrderWhenTogetherTheyHoldTheAmount() {
        TestStore first = new TestStore(3);
        TestStore second = new TestStore(10);

        assertEquals(5, HandIn.take(List.of(first, second), 5));

        assertEquals(0, first.held);
        assertEquals(8, second.held);
    }

    @Test
    void takesNothingWhenTheStoresHoldOnlyPartOfTheAmount() {
        TestStore first = new TestStore(3);
        TestStore second = new TestStore(1);

        assertEquals(0, HandIn.take(List.of(first, second), 5));

        assertEquals(3, first.held);
        assertEquals(1, second.held);
        assertEquals(0, first.commits + second.commits);
    }

    @Test
    void storesAfterTheAmountIsFoundAreNotAsked() {
        TestStore first = new TestStore(5);
        TestStore second = new TestStore(5);

        assertEquals(5, HandIn.take(List.of(first, second), 5));

        assertEquals(0, second.simulations + second.commits);
        assertEquals(5, second.held);
    }

    @Test
    void takesTheWholeAmountFromOneStore() {
        TestStore store = new TestStore(5);

        assertEquals(5, HandIn.take(List.of(store), 5));

        assertEquals(0, store.held);
    }

    @Test
    void noStoresHoldNothing() {
        assertEquals(0, HandIn.take(List.of(), 1));
    }

    @Test
    void storeThatTakesLessThanItSimulatedIsABug() {
        HandIn.Source liar = (amount, simulate) -> simulate ? amount : amount - 1;

        assertThrows(IllegalStateException.class, () -> HandIn.take(List.of(liar), 5));
    }
}
