package com.lesofn.archforge.user.internal.service;

import static com.lesofn.archforge.user.testing.UserTestBuilder.aUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.common.auth.UserDirectory.UserSummary;
import com.lesofn.archforge.user.internal.dao.SysUserRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserDirectoryImplTest {

    @Mock
    private SysUserRepository userRepository;

    @InjectMocks
    private UserDirectoryImpl directory;

    @Test
    void deletedUsersAreAbsentAndABlankNicknameFallsBackToTheUsername() {
        when(userRepository.findAllById(List.of(1L, 2L, 3L))).thenReturn(List.of(
                aUser().withUserId(1L).withUsername("zhang").withNickname("张三").withDeptId(101L).build(),
                aUser().withUserId(2L).withUsername("li").withNickname(" ").withDeptId(102L).build(),
                aUser().withUserId(3L).withUsername("gone").deleted().build()));

        Map<Long, UserSummary> found = directory.findByIds(List.of(1L, 2L, 3L));

        assertEquals(Map.of(1L, new UserSummary(1L, "张三", 101L), 2L, new UserSummary(2L, "li", 102L)), found);
    }

    @Test
    void noIdsMeansNoQuery() {
        assertTrue(directory.findByIds(List.of()).isEmpty());
        verifyNoInteractions(userRepository);
    }
}
