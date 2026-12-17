package com.offerdesk.common.backup;

import java.nio.file.Path;

/**
 * Offsite destination for encrypted database backups.
 *
 * <p>Implementations must not expose credentials or backup content in logs.
 */
public interface BackupOffsiteStore {

    boolean enabled();

    /**
     * Uploads one local backup file under its file name.
     *
     * @throws IllegalStateException when the remote upload fails
     */
    void upload(Path file, String fileName);

    /**
     * Deletes remote backups older than {@code retentionDays}.
     *
     * @return number of remote backup objects deleted
     */
    int cleanupExpired(int retentionDays);

    static BackupOffsiteStore disabled() {
        return new BackupOffsiteStore() {
            @Override
            public boolean enabled() {
                return false;
            }

            @Override
            public void upload(Path file, String fileName) {
                // no-op when offsite backup is disabled
            }

            @Override
            public int cleanupExpired(int retentionDays) {
                return 0;
            }
        };
    }
}
