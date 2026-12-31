package com.lesofn.archforge.user.api.service;

import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.domain.query.SysUserQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

public interface SysUserService {
    Optional<SysUser> findById(Long id);

    Optional<SysUser> findByUsername(String username);

    Optional<SysUser> findByEmail(String email);

    Optional<SysUser> findByPhoneNumber(String phoneNumber);

    Page<SysUser> findAll(Pageable pageable);

    Page<SysUser> findAll(Specification<SysUser> spec, Pageable pageable);

    List<SysUser> findAll();

    SysUser create(SysUser user);

    SysUser update(SysUser user);

    void deleteById(Long id);

    void softDeleteById(Long id);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    void updateLoginInfo(Long userId, String loginIp);

    void resetPassword(Long userId, String newPassword);

    Page<SysUser> searchUsers(SysUserQuery query, Pageable pageable);

    void updateStatus(Long userId, Integer status);

    void updatePassword(Long userId, String newPassword);

    void updateProfile(Long userId, @Nullable String username, @Nullable String nickname,
            @Nullable String phoneNumber, @Nullable String email, @Nullable Integer sex,
            @Nullable String remark, @Nullable Long deptId);

    /** Updates only the public self-service fields; callers resolve the user from the authenticated session. */
    void updateOwnProfile(Long userId, String nickname, String avatar);

    void assignRole(Long userId, Long roleId);

    List<SysUser> findActiveUsers();

    List<SysUser> findByDeptId(Long deptId);

    @Nullable
    SysUser getUserByUserName(String username);

    /** Users that are not soft-deleted (admin dashboard). */
    long countNotDeleted();

    /** Users that are not soft-deleted and were created before {@code instant} (admin dashboard trend). */
    long countCreatedBefore(LocalDateTime instant);

    /** Users that are not soft-deleted and have the given status (C-end dashboard). */
    long countNotDeletedWithStatus(Integer status);
}
