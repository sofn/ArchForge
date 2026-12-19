package com.lesofn.archforge.server.admin.controller.file;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.file.FileStorageService;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class FileControllerDeleteTest {

    private final FileStorageService fileStorageService = mock(FileStorageService.class);
    private final SysFileService fileService = mock(SysFileService.class);
    private final FileController controller = new FileController(fileStorageService, fileService, new ArchForgeProperties());

    @Test
    void deletesDatabaseRowBeforeStorageObject() {
        SysFile file = new SysFile().setFileId(10L).setStoragePath("2026/12/a.png");
        when(fileService.findById(10L)).thenReturn(Optional.of(file));

        assertTrue(controller.deleteFile(10L));

        InOrder order = inOrder(fileService, fileStorageService);
        order.verify(fileService).deleteById(10L);
        order.verify(fileStorageService).delete("2026/12/a.png");
    }

    @Test
    void preservesStorageObjectWhenDatabaseDeleteFails() {
        SysFile file = new SysFile().setFileId(11L).setStoragePath("2026/12/b.png");
        when(fileService.findById(11L)).thenReturn(Optional.of(file));
        doThrow(new RuntimeException("db failure")).when(fileService).deleteById(11L);

        assertThrows(RuntimeException.class, () -> controller.deleteFile(11L));

        verify(fileStorageService, never()).delete("2026/12/b.png");
    }

    @Test
    void returnsTrueAndLogsWarningWhenStorageDeleteFailsAfterDbDelete() {
        SysFile file = new SysFile().setFileId(12L).setStoragePath("2026/12/c.png");
        when(fileService.findById(12L)).thenReturn(Optional.of(file));
        doThrow(new RuntimeException("s3 timeout")).when(fileStorageService).delete("2026/12/c.png");

        assertTrue(controller.deleteFile(12L));

        verify(fileService).deleteById(12L);
    }
}
