package com.lesofn.archforge.server.admin.controller.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.file.FileStorageService;
import com.lesofn.archforge.server.admin.dto.request.FileListRequest;
import com.lesofn.archforge.user.api.service.SysFileService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/** pageSize went into PageRequest unchecked: 0 was a 500, and a huge value read the whole table. */
class FileControllerPageSizeTest {

    private final SysFileService fileService = mock(SysFileService.class);
    private final FileController controller = new FileController(mock(
            FileStorageService.class), fileService, new ArchForgeProperties());

    @Test
    void pageSizeIsKeptBetweenOneAndAHundred() {
        when(fileService.findFiles(anyString(), anyString(), any())).thenReturn(new PageImpl<>(List.of()));

        assertEquals(1, pageSizeUsedFor(0));
        assertEquals(100, pageSizeUsedFor(100000));
    }

    private int pageSizeUsedFor(int requested) {
        FileListRequest params = new FileListRequest();
        params.setPageSize(requested);
        controller.listFiles(params);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(fileService, org.mockito.Mockito.atLeastOnce()).findFiles(anyString(), anyString(), pageable.capture());
        return pageable.getValue().getPageSize();
    }
}
