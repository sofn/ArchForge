package com.lesofn.archforge.server.admin.service.metatable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.stp.StpInterface;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class MetaTablePermissionServiceTest {

    private StpInterface previous;
    private List<String> permissions = List.of();

    @BeforeEach
    void setUp() {
        previous = SaManager.getStpInterface();
        SaManager.setStpInterface(new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return StpAdminUtil.TYPE.equals(loginType) ? permissions : List.of();
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return List.of();
            }
        });
    }

    @AfterEach
    void restorePermissionProvider() {
        SaManager.setStpInterface(previous);
    }

    @Test
    void tableGrantsCannotReadOrMutateAnotherTableForAnyAction() {
        for (MetaTablePermission.Action action : MetaTablePermission.Action.values()) {
            permissions = List.of("table_a:" + action.key());
            MetaTablePermissionService.require(42L, "table_a", action);
            assertThrows(NotPermissionException.class, () -> MetaTablePermissionService.require(42L, "table_b", action));
        }
        permissions = List.of("meta-table:*");
        assertThrows(NotPermissionException.class, () -> MetaTablePermissionService.require(42L, "table_a",
                MetaTablePermission.Action.ADD));
    }

    @Test
    void wildcardWorksAndMissingOrMalformedGrantsFailClosed() {
        permissions = List.of("*");
        for (MetaTablePermission.Action action : MetaTablePermission.Action.values()) {
            MetaTablePermissionService.require(42L, "table_b", action);
        }
        assertThrows(MetaTableException.class, () -> MetaTablePermissionService.require(42L, "x;DROP TABLE",
                MetaTablePermission.Action.IMPORT));
        permissions = List.of();
        assertThrows(NotPermissionException.class, () -> MetaTablePermissionService.require(42L, "table_a",
                MetaTablePermission.Action.LIST));
    }

    @Test
    void visibilityIsAppliedBeforePaginationAndDisabledTablesStayHidden() {
        MetaTable disabled = table("disabled");
        disabled.setStatus(0);
        Page<MetaTable> page = MetaTablePermissionService.pageReadable(
                List.of(table("hidden"), table("table_a"), table("table_b"), disabled), PageRequest.of(0, 1),
                code -> !"hidden".equals(code));
        assertEquals(List.of("table_a"), page.getContent().stream().map(MetaTable::getTableCode).toList());
        assertEquals(2, page.getTotalElements());
    }

    private static MetaTable table(String code) {
        MetaTable table = new MetaTable();
        table.setTableCode(code);
        table.setStatus(1);
        return table;
    }
}
