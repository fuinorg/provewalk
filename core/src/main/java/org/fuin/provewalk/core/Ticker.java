package org.fuin.provewalk.core;

import java.time.Duration;

/** Source of elapsed time, replaceable in tests. */
interface Ticker {

    /** Uses the system. */
    Ticker SYSTEM = new Ticker() {

        @Override
        public long nanos() {
            return System.nanoTime();
        }

        @Override
        public void sleep(Duration duration) throws InterruptedException {
            Thread.sleep(duration);
        }
    };

    /** Nanoseconds since an arbitrary fixed point. */
    long nanos();

    /** Waits. */
    void sleep(Duration duration) throws InterruptedException;

    /** Time elapsed since an earlier value of {@link #nanos()}. */
    default Duration since(long start) {
        return Duration.ofNanos(nanos() - start);
    }
}
