package com.offerdesk.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.aliyun.oss.OSS;
import org.junit.jupiter.api.Test;

class OssFileStorageTest {

    @Test
    void buildsAndParsesPublicAvatarUrls() {
        OssFileStorage storage = new OssFileStorage(mock(OSS.class), "offerdesk-test",
                "avatars/", "https://cdn.example.com", true);

        String url = storage.url("58-a.jpg");

        assertThat(url).isEqualTo("https://cdn.example.com/avatars/58-a.jpg");
        assertThat(storage.keyFromUrl(url)).isEqualTo("58-a.jpg");
        assertThat(storage.keyFromUrl("/media/avatars/58-a.jpg")).isNull();
    }

    @Test
    void privateStorageDoesNotExposePublicUrl() {
        OssFileStorage storage = new OssFileStorage(mock(OSS.class), "offerdesk-test",
                "resumes/", null, false);

        assertThat(storage.url("58/a.pdf")).isEqualTo("58/a.pdf");
        assertThat(storage.keyFromUrl("58/a.pdf")).isNull();
    }
}
