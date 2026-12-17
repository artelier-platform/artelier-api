package com.artelier.api.shared.transaction;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs a task after the current transaction commits, or immediately if no
 * transaction is active.
 *
 * <p>Used to defer external side effects (such as deleting Cloudinary assets)
 * until the database changes are durable, so a rollback leaves the external
 * state untouched.</p>
 */
public final class AfterCommitExecutor {

    private AfterCommitExecutor() {
        // utility class
    }

    /**
     * Runs {@code task} after the current transaction commits, or immediately
     * if there is no active transaction synchronization.
     *
     * @param task the task to run; must not be {@code null}
     */
    public static void run(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            task.run();
                        }
                    });
        } else {
            task.run();
        }
    }
}
