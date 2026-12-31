package com.lesofn.archforge.server.admin.aspect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableDesignerController;
import com.lesofn.archforge.server.admin.dto.request.MetaTableCreateRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableImportRequest;
import java.lang.reflect.Method;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;

class LogAspectTest {

    @Log(summary = "删除元表格", includeTarget = true)
    void sampleTarget(String tableCode, Long dataId, Boolean force, java.util.Map<String, Object> body) {
    }

    @Log(includeTarget = false)
    void sampleNoTarget(String tableCode) {
    }

    private MethodSignature signatureOf(String name) throws NoSuchMethodException {
        Method method = LogAspectTest.class.getDeclaredMethod(name,
                name.equals("sampleTarget")
                        ? new Class<?>[] {
                                String.class, Long.class, Boolean.class, java.util.Map.class
                        }
                        : new Class<?>[] {
                                String.class
                        });
        MethodSignature signature = mock(MethodSignature.class);
        org.mockito.Mockito.when(signature.getMethod()).thenReturn(method);
        return signature;
    }

    @Test
    void includeTargetAppendsOnlyScalarIdentifiers() throws Exception {
        Method method = LogAspectTest.class.getDeclaredMethod("sampleTarget", String.class, Long.class, Boolean.class,
                java.util.Map.class);
        Log log = method.getAnnotation(Log.class);

        String summary = LogAspect.resolveSummary(log, signatureOf("sampleTarget"),
                new Object[] {
                        "meta_customer", 42L, true, java.util.Map.of("k", "v")
                });

        assertEquals("删除元表格 [meta_customer, 42]", summary);
        assertFalse(summary.contains("k"));
    }

    @Test
    void includeTargetDisabledKeepsStaticSummary() throws Exception {
        Method method = LogAspectTest.class.getDeclaredMethod("sampleNoTarget", String.class);
        Log log = method.getAnnotation(Log.class);

        assertEquals("", LogAspect.resolveSummary(log, signatureOf("sampleNoTarget"), new Object[] {
                "meta_x"
        }));
    }

    @Test
    void summaryIsCappedBelowDatabaseColumnLimit() throws Exception {
        Method method = LogAspectTest.class.getDeclaredMethod("sampleTarget", String.class, Long.class, Boolean.class,
                java.util.Map.class);
        Log log = method.getAnnotation(Log.class);

        String summary = LogAspect.resolveSummary(log, signatureOf("sampleTarget"),
                new Object[] {
                        "t".repeat(400), 1L, null, null
                });

        assertTrue(summary.length() <= 250, String.valueOf(summary.length()));
    }

    @Test
    void createAuditIncludesOnlyTheDtoTableCode() throws Exception {
        Method method = MetaTableDesignerController.class.getDeclaredMethod("create", MetaTableCreateRequest.class);
        MethodSignature signature = mock(MethodSignature.class);
        org.mockito.Mockito.when(signature.getMethod()).thenReturn(method);
        MetaTableCreateRequest request = new MetaTableCreateRequest();
        request.setTableCode("audit_create");
        request.setTableName("private display name");

        String summary = LogAspect.resolveSummary(method.getAnnotation(Log.class), signature, new Object[] {
                request
        });

        assertTrue(summary.contains("audit_create"), summary);
        assertFalse(summary.contains("private display name"), summary);
    }

    @Test
    void importAuditIncludesOnlyThePhysicalTableName() throws Exception {
        Method method = MetaTableDesignerController.class.getDeclaredMethod("importTable", MetaTableImportRequest.class);
        MethodSignature signature = mock(MethodSignature.class);
        org.mockito.Mockito.when(signature.getMethod()).thenReturn(method);
        MetaTableImportRequest request = new MetaTableImportRequest();
        request.setTableName("audit_import");
        request.setDisplayName("private display name");

        String summary = LogAspect.resolveSummary(method.getAnnotation(Log.class), signature, new Object[] {
                request
        });

        assertTrue(summary.contains("audit_import"), summary);
        assertFalse(summary.contains("private display name"), summary);
    }
}
