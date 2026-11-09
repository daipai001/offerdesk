package com.offerdesk.common.storage;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class StorageConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(StorageConfig.class);

    @Test
    void localModeCreatesLocalStorages() {
        runner.withPropertyValues(
                "offerdesk.storage.type=local",
                "offerdesk.storage.avatar-dir=target/test-storage/avatars",
                "offerdesk.storage.resume-dir=target/test-storage/resumes",
                "offerdesk.storage.export-dir=target/test-storage/exports"
        ).run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            assertThat(context.getBean("avatarFileStorage", FileStorage.class))
                    .isInstanceOf(LocalFileStorage.class);
            assertThat(context.getBean("resumeFileStorage", FileStorage.class))
                    .isInstanceOf(LocalFileStorage.class);
            assertThat(context.getBean("exportFileStorage", FileStorage.class))
                    .isInstanceOf(LocalFileStorage.class);
        });
    }

    @Test
    void ossModeCreatesRemoteStorages() {
        runner.withPropertyValues(
                "offerdesk.storage.type=oss",
                "offerdesk.storage.oss.endpoint=https://oss-cn-hangzhou.aliyuncs.com",
                "offerdesk.storage.oss.bucket=offerdesk-test",
                "offerdesk.storage.oss.access-key-id=test-access-key",
                "offerdesk.storage.oss.access-key-secret=test-secret"
        ).run(context -> {
            assertThat(context.getStartupFailure()).isNull();
            FileStorage avatar = context.getBean("avatarFileStorage", FileStorage.class);
            assertThat(avatar).isInstanceOf(OssFileStorage.class);
            assertThat(avatar.remote()).isTrue();
            assertThat(avatar.url("58-a.jpg"))
                    .isEqualTo("https://offerdesk-test.oss-cn-hangzhou.aliyuncs.com/avatars/58-a.jpg");
            assertThat(avatar.keyFromUrl(avatar.url("58-a.jpg"))).isEqualTo("58-a.jpg");
            assertThat(context.getBean("resumeFileStorage", FileStorage.class).remote()).isTrue();
            assertThat(context.getBean("exportFileStorage", FileStorage.class).remote()).isTrue();
        });
    }
}
