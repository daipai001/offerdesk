package com.offerdesk.module.user.storage.service;

import com.offerdesk.common.storage.FileStorage;
import com.offerdesk.common.storage.StorageException;
import com.offerdesk.module.user.storage.domain.entity.FileCleanupTaskEntity;
import com.offerdesk.module.user.storage.mapper.FileCleanupMapper;
import com.offerdesk.module.user.storage.support.AvatarStorage;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileCleanupServiceTest {

    private FileCleanupMapper mapper;
    private FileStorage exportStorage;
    private FileStorage resumeStorage;
    private AvatarStorage avatarStorage;
    private FileCleanupService service;

    @BeforeEach
    void setUp() {
        mapper = mock(FileCleanupMapper.class);
        exportStorage = mock(FileStorage.class);
        resumeStorage = mock(FileStorage.class);
        avatarStorage = mock(AvatarStorage.class);
        service = new FileCleanupService(mapper, exportStorage, resumeStorage, avatarStorage);
    }

    @Test
    void enqueueRegistersAllThreeTargets() {
        service.enqueue(7L);

        verify(mapper).enqueue(7L, "export", "7/");
        verify(mapper).enqueue(7L, "resume", "7/");
        verify(mapper).enqueue(7L, "avatar", "");
    }

    @Test
    void runsPendingTasksAndMarksDone() {
        when(mapper.listPendingForUser(7L)).thenReturn(List.of(
                task(1L, "export", "7/"), task(2L, "resume", "7/"), task(3L, "avatar", "")));

        service.readyAndRun(7L);

        verify(exportStorage).deletePrefix("7/");
        verify(resumeStorage).deletePrefix("7/");
        verify(avatarStorage).deleteAllForUser(7L);
        verify(mapper, times(3)).markDone(anyLong());
    }

    @Test
    void keepsTaskRetryableWhenStorageFails() {
        doThrow(new StorageException("oss down")).when(exportStorage).deletePrefix("7/");
        when(mapper.listPendingForUser(7L)).thenReturn(List.of(task(1L, "export", "7/")));

        service.readyAndRun(7L);

        verify(mapper).markFailure(eq(1L), eq("READY"), contains("oss down"), any(LocalDateTime.class));
    }

    private static FileCleanupTaskEntity task(long id, String type, String prefix) {
        FileCleanupTaskEntity task = new FileCleanupTaskEntity();
        task.id = id;
        task.userId = 7L;
        task.storageType = type;
        task.prefix = prefix;
        task.status = "READY";
        task.attempts = 0;
        return task;
    }
}
