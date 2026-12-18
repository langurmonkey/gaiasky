/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

/**
 * Row-parallel helper for the grid loops of the generator: the range [0, rows) is split into
 * chunks and run on the common ForkJoin pool.
 * <p>
 * Every call site is either a pure per-cell kernel or accumulates into integer-valued arrays
 * (so the sum does not depend on the chunking), which keeps the output bit-identical to the
 * serial run. Reductions in floating point, and the sequential stages (priority-flood, the
 * drainage walk, the talus sweep), stay on the calling thread on purpose. The gyre solver is
 * the one exception to the exactness rule: it runs as a red-black sweep, which is a different
 * iteration from the reference's in-place one (see {@link #redBlack}).
 */
final class Par {

    /** Chunks per core: enough to balance the tail, few enough to keep the overhead tiny. */
    private static final int CHUNKS_PER_CORE = 4;

    private Par() {
    }

    /** A chunk of work over [from, to). */
    @FunctionalInterface
    interface Range {
        void run(int from, int to);
    }

    /**
     * Threads to use. {@code -Dgaiasky.tectonic.serial=true} forces a single thread, which
     * has to give the same output as the parallel run and is the way to check that.
     */
    static int cores() {
        if (Boolean.getBoolean("gaiasky.tectonic.serial")) return 1;
        return FastMath.max(1, Runtime.getRuntime().availableProcessors());
    }

    /** Runs {@code body} over disjoint ranges covering [0, n), in parallel. */
    static void range(int n, Range body) {
        if (n <= 0) return;
        int chunks = FastMath.min(n, cores() * CHUNKS_PER_CORE);
        if (chunks <= 1 || cores() <= 1) {
            body.run(0, n);
            return;
        }
        IntStream.range(0, chunks).parallel().forEach(c -> {
            int from = (int) ((long) c * n / chunks);
            int to = (int) ((long) (c + 1) * n / chunks);
            if (from < to) body.run(from, to);
        });
    }

    /** One cell of a red-black sweep; {@code colour} is {@code (x + y) & 1}. */
    @FunctionalInterface
    interface ColourOp {
        void at(int x, int y, int i, int colour);
    }

    /**
     * Red-black sweep over rows [1, H-1) repeated {@code iterations} times. Cells of one
     * colour are updated from the values of the other, and the colours alternate, so a whole
     * half-sweep runs in parallel with a barrier between the halves.
     * <p>
     * The pool and the barrier are set up once per call and the workers loop over all the
     * iterations inside, so the only per-half-sweep cost is the barrier itself.
     */
    static void redBlack(int W, int H, int iterations, ColourOp op) {
        if (iterations <= 0 || H < 3) return;
        int threads = cores();
        if (threads <= 1) {
            for (int it = 0; it < iterations; it++) {
                for (int c = 0; c < 2; c++) {
                    for (int y = 1; y < H - 1; y++) {
                        for (int x = c ^ (y & 1); x < W; x += 2) op.at(x, y, y * W + x, c);
                    }
                }
            }
            return;
        }

        int rows = H - 2;
        int parties = FastMath.min(threads, FastMath.max(1, rows));
        CyclicBarrier barrier = new CyclicBarrier(parties);
        List<Future<?>> futures;
        try (ExecutorService pool = Executors.newFixedThreadPool(parties)) {
            futures = new ArrayList<>(parties);
            for (int t = 0; t < parties; t++) {
                int from = 1 + (int) ((long) t * rows / parties);
                int to = 1 + (int) ((long) (t + 1) * rows / parties);
                futures.add(pool.submit(() -> {
                    try {
                        for (int it = 0; it < iterations; it++) {
                            for (int c = 0; c < 2; c++) {
                                for (int y = from; y < to; y++) {
                                    int row = y * W;
                                    for (int x = c ^ (y & 1); x < W; x += 2) op.at(x, y, row + x, c);
                                }
                                barrier.await();
                            }
                        }
                    } catch (Throwable e) {
                        /* Break the barrier so the other parties do not wait forever. */
                        barrier.reset();
                        throw e;
                    }
                    return null;
                }));
            }
            pool.shutdown();
        }
        try {
            for (Future<?> f : futures) f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        }
    }
}
