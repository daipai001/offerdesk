package com.offerdesk.module.user.storage.support;

import com.offerdesk.common.storage.LocalFileStorage;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void savesAndDeletesLocalAvatar() throws Exception {
        Path avatarDir = tempDir.resolve("avatars");
        LocalFileStorage storage = new LocalFileStorage(avatarDir.toString(), "/media/avatars/");
        AvatarStorage avatarStorage = new AvatarStorage(storage, avatarDir.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[] {1, 2, 3});

        String url = avatarStorage.save(58L, file);

        assertThat(url).startsWith("/media/avatars/58-").endsWith(".png");
        String filename = url.substring("/media/avatars/".length());
        assertThat(Files.exists(avatarDir.resolve(filename))).isTrue();

        avatarStorage.delete(url);
        assertThat(Files.exists(avatarDir.resolve(filename))).isFalse();
    }
}
