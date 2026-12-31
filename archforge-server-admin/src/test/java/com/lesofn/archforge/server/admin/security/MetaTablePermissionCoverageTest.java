package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckLogin;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermission;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermission.Action;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import org.springframework.web.bind.annotation.PathVariable;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableController;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableDesignerController;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Meta-table endpoints read, rewrite and export arbitrary business tables: every handler must
 * carry its own method-level permission. {@code AdminPermissionCoverageTest} only proves a
 * class-level login/role guard — which let {@code export} ship open to every ADMIN.
 */
@Tag("contract")
class MetaTablePermissionCoverageTest {

    private static final Map<String, Action> RUNTIME_ACTIONS = Map.of("list", Action.LIST, "detail", Action.LIST,
            "listData", Action.LIST, "createData", Action.ADD, "updateData", Action.EDIT, "deleteData", Action.REMOVE,
            "export", Action.EXPORT, "importData", Action.IMPORT);

    @Test
    void everyRuntimeHandlerUsesTheAdminTargetTableAuthorizer() {
        SaCheckLogin login = MetaTableController.class.getAnnotation(SaCheckLogin.class);
        assertNotNull(login);
        assertEquals(StpAdminUtil.TYPE, login.type());
        Set<String> handlers = new HashSet<>();
        for (Method method : MetaTableController.class.getDeclaredMethods()) {
            if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                continue;
            }
            handlers.add(method.getName());
            MetaTablePermission permission = method.getAnnotation(MetaTablePermission.class);
            assertNotNull(permission, method.toString());
            assertEquals(RUNTIME_ACTIONS.get(method.getName()), permission.value(), method.toString());
            assertEquals("list".equals(method.getName()), permission.catalog(), method.toString());
            if (!permission.catalog()) {
                assertEquals(String.class, method.getParameterTypes()[0], method.toString());
                assertEquals("tableCode", method.getParameters()[0].getName(), method.toString());
                assertNotNull(method.getParameters()[0].getAnnotation(PathVariable.class), method.toString());
            }
        }
        assertEquals(RUNTIME_ACTIONS.keySet(), handlers, "every runtime handler needs an explicit action contract");
    }

    @Test
    void everyDesignerHandlerRetainsItsStaticAdminPermission() {
        List<String> unguarded = new ArrayList<>();
        for (Method method : MetaTableDesignerController.class.getDeclaredMethods()) {
            if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                continue;
            }
            SaCheckPermission permission = method.getAnnotation(SaCheckPermission.class);
            String expected = "generate".equals(method.getName()) ? "meta-table:generate" : "meta-table:design";
            if (permission == null || !StpAdminUtil.TYPE.equals(permission.type()) ||
                    !Arrays.equals(new String[] {
                            expected
                    }, permission.value()) || Arrays.stream(permission.value())
                            .anyMatch(v -> Set.of("meta-table:list", "meta-table:add", "meta-table:edit",
                                    "meta-table:remove").contains(v))) {
                unguarded.add(method.getName());
            }
        }
        assertEquals(List.of(), unguarded);
    }

    @Test
    void importAndExportHaveIndependentTableActions() {
        assertEquals(Action.EXPORT, RUNTIME_ACTIONS.get("export"));
        assertEquals(Action.IMPORT, RUNTIME_ACTIONS.get("importData"));
    }

    /** The menu seed (id 93) and the admin UI both say meta-table:generate; the endpoint used to check meta-table:edit. */
    @Test
    void generateRequiresTheGeneratePermission() {
        Method generate = Arrays.stream(MetaTableDesignerController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("generate"))
                .findFirst()
                .orElseThrow();

        assertEquals(List.of("meta-table:generate"), Arrays.asList(generate.getAnnotation(SaCheckPermission.class).value()));
    }

    /** tableCode is the public identity (ADR-0008) — copy must not hand out the environment-specific database id. */
    @Test
    void copyAnswersWithTheNewTableCode() throws NoSuchMethodException {
        assertEquals(String.class, MetaTableDesignerController.class.getMethod("copy", String.class).getReturnType());
    }
}
