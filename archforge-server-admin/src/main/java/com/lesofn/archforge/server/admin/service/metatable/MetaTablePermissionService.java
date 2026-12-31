package com.lesofn.archforge.server.admin.service.metatable;

import cn.dev33.satoken.exception.NotPermissionException;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.jspecify.annotations.Nullable;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Checks the Admin realm before a runtime handler and filters the catalog before external pagination. */
@Aspect
@Service
@Order(1)
public class MetaTablePermissionService {

    @Before("@annotation(permission)")
    public void authorize(JoinPoint invocation, MetaTablePermission permission) {
        StpAdminUtil.checkLogin();
        if (permission.catalog()) {
            return;
        }
        Object[] args = invocation.getArgs();
        if (args.length == 0 || !(args[0] instanceof String tableCode)) {
            throw new IllegalStateException("Runtime permission handler must take tableCode as its first argument");
        }
        require(StpAdminUtil.getLoginIdAsLong(), tableCode, permission.value());
    }

    static void require(Object loginId, String tableCode, MetaTablePermission.Action action) {
        if (!tableCode.matches("[a-z][a-z0-9_]{0,62}")) {
            throw new MetaTableException(MetaTableErrorCode.META_TABLE_CODE_INVALID);
        }
        String permission = tableCode + ":" + action.key();
        if (!StpAdminUtil.STP_LOGIC.hasPermission(loginId, permission)) {
            throw new NotPermissionException(permission, StpAdminUtil.TYPE);
        }
    }

    public static Page<MetaTable> listReadable(MetaDefinitionRegistry definitions, @Nullable String keyword,
            Pageable pageable) {
        StpAdminUtil.checkLogin();
        List<MetaTable> all = new ArrayList<>();
        Page<MetaTable> scan;
        int page = 0;
        do {
            scan = definitions.listEnabled(keyword, PageRequest.of(page++, 200, Sort.by("tableCode")));
            all.addAll(scan.getContent());
        } while (scan.hasNext());
        return pageReadable(all, pageable, tableCode -> StpAdminUtil.STP_LOGIC.hasPermission(tableCode + ":list"));
    }

    static Page<MetaTable> pageReadable(List<MetaTable> tables, Pageable pageable, Predicate<String> canRead) {
        List<MetaTable> visible = tables.stream().filter(MetaTable::isEnabled)
                .filter(table -> !Boolean.TRUE.equals(table.getDeleted()))
                .filter(table -> canRead.test(table.getTableCode())).toList();
        int from = (int) Math.min(pageable.getOffset(), visible.size());
        int to = (int) Math.min((long) from + pageable.getPageSize(), visible.size());
        return new PageImpl<>(visible.subList(from, to), pageable, visible.size());
    }
}
