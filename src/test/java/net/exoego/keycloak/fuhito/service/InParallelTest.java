package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InParallelTest {

    @Test
    void runsTasksAtTheSameTime() {
        CountDownLatch bothStarted = new CountDownLatch(2);
        List<Runnable> tasks = new ArrayList<>();
        Set<String> done = ConcurrentHashMap.newKeySet();
        for (String name : List.of("a", "b")) {
            tasks.add(() -> {
                bothStarted.countDown();
                try {
                    // Each task waits for the other, so they end only when both run at once.
                    assertTrue(bothStarted.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                done.add(name);
            });
        }

        InParallel.runAll(tasks, 2);

        assertEquals(Set.of("a", "b"), done);
    }

    @Test
    void runsEveryTaskAndThrowsTheFirstFailure() {
        Set<String> done = ConcurrentHashMap.newKeySet();
        IllegalArgumentException first = new IllegalArgumentException("first");
        List<Runnable> tasks = List.of(
                () -> done.add("before"),
                () -> {
                    throw first;
                },
                () -> {
                    throw new IllegalStateException("second");
                },
                () -> done.add("after"));

        assertSame(first, assertThrows(IllegalArgumentException.class, () -> InParallel.runAll(tasks, 2)));
        assertEquals(Set.of("before", "after"), done);
        InParallel.runAll(List.of(), 2);
    }

    @Test
    void wrapsAFailureThatIsNotARuntimeException() {
        List<Runnable> tasks = List.of(() -> {
            throw new AssertionError("broken");
        });

        assertInstanceOf(AssertionError.class,
                assertThrows(IllegalStateException.class, () -> InParallel.runAll(tasks, 1)).getCause());
    }

    // The task waits, so the wait for it is still going when the interrupt comes. A task that already ended gives
    // its result without a look at the interrupt.
    @Test
    void anInterruptStopsTheWaitAndKeepsTheFlag() {
        CountDownLatch release = new CountDownLatch(1);
        Runnable waiting = () -> {
            try {
                assertTrue(release.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        };
        Thread.currentThread().interrupt();
        try {
            assertThrows(IllegalStateException.class, () -> InParallel.runAll(List.of(waiting), 1));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
            release.countDown();
        }
    }
}
