package com.lesofn.archforge.user.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.user.internal.dao.SysJobLogRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SysJobLogServiceImplTest {
    @Mock
    private SysJobLogRepository repository;

    @Test
    void cleanupReportsTheNumberRemovedWithoutAlteringCutoff() {
        LocalDateTime cutoff = LocalDateTime.of(2026, 12, 1, 3, 0);
        when(repository.deleteBefore(cutoff)).thenReturn(3);
        assertEquals(3, new SysJobLogServiceImpl(repository).deleteBefore(cutoff));
        verify(repository).deleteBefore(cutoff);
    }
}
