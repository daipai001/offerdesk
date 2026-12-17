package com.offerdesk.common.backup;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.offerdesk.common.storage.StorageProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.DisposableBean;

class BackupOffsiteConfigTest {

    private final BackupOffsiteConfig config = new BackupOffsiteConfig();

    @Test
    void disabledByDefault() {
        BackupOffsiteProperties properties = new BackupOffsiteProperties();

        BackupOffsiteStore store = config.backupOffsiteStore(properties, new StorageProperties());

        assertFalse(store.enabled());
    }

    @Test
    void rejectsUnsupportedType() {
        BackupOffsiteProperties properties = enabledProperties();
        properties.setType("s3");

        assertThrows(IllegalStateException.class,
                () -> config.backupOffsiteStore(properties, new StorageProperties()));
    }

    @Test
    void rejectsMissingCredentials() {
        BackupOffsiteProperties properties = enabledProperties();

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> config.backupOffsiteStore(properties, new StorageProperties()));

        assertTrue(error.getMessage().contains("BACKUP_OFFSITE_ENDPOINT"));
    }

    @Test
    void fallsBackToStorageOssConfiguration() throws Exception {
        BackupOffsiteProperties properties = enabledProperties();
        StorageProperties storage = mock(StorageProperties.class);
        StorageProperties.Oss oss = new StorageProperties.Oss();
        oss.setEndpoint("https://oss-cn-hangzhou.aliyuncs.com");
        oss.setBucket("offerdesk-test");
        oss.setAccessKeyId("test-ak");
        oss.setAccessKeySecret("test-sk");
        org.mockito.Mockito.when(storage.getOss()).thenReturn(oss);

        BackupOffsiteStore store = config.backupOffsiteStore(properties, storage);

        assertTrue(store.enabled());
        ((DisposableBean) store).destroy();
    }

    private static BackupOffsiteProperties enabledProperties() {
        BackupOffsiteProperties properties = new BackupOffsiteProperties();
        properties.setEnabled(true);
        return properties;
    }
}
