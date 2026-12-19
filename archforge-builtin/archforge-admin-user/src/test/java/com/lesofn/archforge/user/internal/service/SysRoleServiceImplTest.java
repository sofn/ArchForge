package com.lesofn.archforge.user.internal.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.user.api.domain.SysRole;
import com.lesofn.archforge.user.internal.dao.SysRoleMenuRepository;
import com.lesofn.archforge.user.internal.dao.SysRoleRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SysRoleServiceImplTest {

    @Mock
    private SysRoleRepository roleRepository;

    @Mock
    private SysRoleMenuRepository roleMenuRepository;

    @InjectMocks
    private SysRoleServiceImpl service;

    @Test
    void deleteByIdAlsoDeletesRoleMenuAssociations() {
        service.deleteById(7L);

        verify(roleRepository).deleteById(7L);
        verify(roleMenuRepository).deleteByRoleId(7L);
    }

    @Test
    void softDeleteByIdMarksDeletedAndDeletesRoleMenuAssociations() {
        SysRole role = new SysRole();
        role.setRoleId(8L);
        role.setDeleted(false);
        when(roleRepository.findById(8L)).thenReturn(Optional.of(role));

        service.softDeleteById(8L);

        assertTrue(Boolean.TRUE.equals(role.getDeleted()));
        verify(roleRepository).save(role);
        verify(roleMenuRepository).deleteByRoleId(8L);
    }
}
