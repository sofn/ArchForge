package com.lesofn.archforge.user.internal.service;

import com.lesofn.archforge.common.auth.UserDirectory;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.internal.dao.SysUserRepository;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class UserDirectoryImpl implements UserDirectory {

    private final SysUserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<Long, UserSummary> findByIds(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .filter(user -> !Boolean.TRUE.equals(user.getDeleted()))
                .collect(Collectors.toMap(SysUser::getUserId, user -> new UserSummary(user.getUserId(), StringUtils
                        .hasText(user.getNickname()) ? user.getNickname() : user.getUsername(), user.getDeptId())));
    }
}
