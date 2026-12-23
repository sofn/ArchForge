package com.lesofn.archforge.common.auth;

import java.util.Collection;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What a business module may ask about users without depending on the user module: do these ids exist, what are they
 * called, which department are they in. The user module implements it.
 */
public interface UserDirectory {

    /** Existing, non-deleted users keyed by id. An id that is unknown or deleted is simply absent. */
    Map<Long, UserSummary> findByIds(Collection<Long> userIds);

    /** {@code displayName} is the nickname, or the username when there is no nickname. */
    record UserSummary(long id, String displayName, @Nullable Long deptId) {
    }
}
