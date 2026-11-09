package com.offerdesk.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.ListObjectsRequest;
import com.aliyun.oss.model.OSSObjectSummary;
import com.aliyun.oss.model.ObjectListing;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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

    @Test
    void uploadUsesPrefixedObjectKey() {
        OSS oss = mock(OSS.class);
        OssFileStorage storage = new OssFileStorage(oss, "offerdesk-test",
                "avatars/", "https://cdn.example.com", true);
        byte[] bytes = "image".getBytes(StandardCharsets.UTF_8);

        storage.put("58-a.jpg", new ByteArrayInputStream(bytes), bytes.length, "image/jpeg");

        verify(oss).putObject(eq("offerdesk-test"), eq("avatars/58-a.jpg"),
                any(java.io.InputStream.class), any(com.aliyun.oss.model.ObjectMetadata.class));
    }

    @Test
    void deletePrefixDeletesListedObjects() {
        OSS oss = mock(OSS.class);
        OssFileStorage storage = new OssFileStorage(oss, "offerdesk-test",
                "resumes/", null, false);
        OSSObjectSummary first = mock(OSSObjectSummary.class);
        OSSObjectSummary second = mock(OSSObjectSummary.class);
        when(first.getKey()).thenReturn("resumes/58/a.pdf");
        when(second.getKey()).thenReturn("resumes/58/b.pdf");
        ObjectListing listing = mock(ObjectListing.class);
        when(listing.getObjectSummaries()).thenReturn(List.of(first, second));
        when(listing.isTruncated()).thenReturn(false);
        when(oss.listObjects(any(ListObjectsRequest.class))).thenReturn(listing);

        storage.deletePrefix("58/");

        verify(oss).deleteObject("offerdesk-test", "resumes/58/a.pdf");
        verify(oss).deleteObject("offerdesk-test", "resumes/58/b.pdf");
    }
}
