package com.artelier.api.shared.rls;

/**
 * Holds thread-scoped database execution context used to support Row-Level Security (RLS) policies.
 *
 * <p>Background workers, webhooks, and scheduled jobs often run without an authenticated user.
 * Marking those executions as system work allows downstream RLS/connection hooks to bypass or adjust
 * tenant-scoped session variables as needed.
 */
public final class DbContext {

    /** Tracks whether the current thread is executing in system mode. */
    private static final ThreadLocal<Boolean> SYSTEM = new ThreadLocal<>();

    private DbContext() {
        // Utility class; prevent instantiation.
    }

    /**
     * Returns whether the current thread is marked as running in system mode.
     *
     * @return {@code true} if system mode is active on this thread, {@code false} otherwise
     */
    public static boolean isSystem() {
        return Boolean.TRUE.equals(SYSTEM.get());
    }

    /**
     * Executes the given task with system mode enabled on the current thread, restoring the prior
     * state on exit.
     *
     * <p>Must be invoked before any database transaction starts if RLS session configuration depends
     * on this flag at transaction open time.
     *
     * @param task the work to execute in system context; must not be {@code null}
     */
    public static void runAsSystem(Runnable task) {
        boolean previous = isSystem();
        SYSTEM.set(true);
        try {
            task.run();
        } finally {
            if (!previous) {
                // Avoid leaking ThreadLocal entries across pooled threads.
                SYSTEM.remove();
            }
        }
    }
}