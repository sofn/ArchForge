package com.lesofn.archforge.meta.table.api.codegen;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.domain.OptionItem;
import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetaTableCodeGeneratorTest {

    @TempDir
    Path tempDir;

    private final MetaTableCodeGenerator generator = new MetaTableCodeGenerator(new CodeGenExtensionRegistry());

    @Test
    void shouldGenerateAllTypes() throws Exception {
        MetaTable table = new MetaTable();
        table.setId(1L);
        table.setTableCode("demo_project");
        table.setTableName("演示项目");
        table.setDescription("测试所有类型生成");

        List<MetaColumn> columns = new ArrayList<>();
        columns.add(column("name", "名称", MetaColumnType.STRING, true, true));
        columns.add(column("description", "描述", MetaColumnType.TEXT, true, true));
        columns.add(column("age", "年龄", MetaColumnType.INTEGER, true, true));
        columns.add(column("price", "价格", MetaColumnType.DECIMAL, true, true, 10, 2));
        columns.add(column("active", "启用", MetaColumnType.BOOLEAN, true, true));
        columns.add(column("birthday", "生日", MetaColumnType.DATE, true, true));
        columns.add(column("event_time", "事件时间", MetaColumnType.DATETIME, true, true));
        columns.add(column("status", "状态", MetaColumnType.ENUM, true, true, new OptionItem("启用", "ENABLED"),
                new OptionItem("禁用", "DISABLED")));
        columns.add(column("metadata", "元数据", MetaColumnType.JSON, true, true));
        columns.add(column("attachment", "附件", MetaColumnType.FILE, true, true));
        columns.add(column("uuid_col", "UUID列", MetaColumnType.UUID, true, true));
        columns.add(column("created_at_tz", "创建时间TZ", MetaColumnType.TIMESTAMPTZ, true, true));
        columns.add(arrayColumn("tags", "标签", MetaColumnType.ARRAY, true, true, "STRING"));
        columns.add(column("location", "位置", MetaColumnType.GEO, true, true));

        CodeGenOptions options = new CodeGenOptions();
        options.setProjectRoot(tempDir);
        options.setBackendOutputDir(tempDir.resolve("backend"));
        options.setFrontendOutputDir(tempDir.resolve("src/views/demo_project"));
        options.setBasePath("/admin/demo-project");
        options.setOverwrite(true);

        GeneratedResult result = generator.generate(table, columns, options);

        Path entityFile = tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/api/domain/DemoProject.java");
        Path controllerFile = tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/internal/web/DemoProjectController.java");
        Path buildGradleFile = tempDir.resolve("backend/build.gradle.kts");
        Path indexVue = tempDir.resolve("src/views/demo_project/index.vue");
        Path typesTs = tempDir.resolve("src/views/demo_project/utils/types.ts");

        assertThat(result.getFiles()).contains(entityFile, controllerFile, indexVue, typesTs);

        String entityContent = Files.readString(entityFile);
        assertThat(entityContent).contains("@JdbcTypeCode(SqlTypes.UUID)");
        assertThat(entityContent).contains("private UUID uuidCol");
        assertThat(entityContent).contains("@JdbcTypeCode(SqlTypes.ARRAY)");
        assertThat(entityContent).contains("private String[] tags");
        assertThat(entityContent).contains("@Type(JsonbStringUserType.class)");
        assertThat(entityContent).contains("private String metadata");
        assertThat(entityContent).contains("private OffsetDateTime createdAtTz");

        String serviceContent = Files.readString(tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/internal/service/DemoProjectService.java"));
        assertThat(serviceContent).contains("QueryHelp.getPredicate(root, criteria, cb)");
        assertThat(serviceContent).contains("DemoProjectQuery.from(request)");
        assertThat(serviceContent).contains("findOne(scoped(byId))", "findAll(scoped(spec), pageable)",
                "dataScopeSpecification.apply(spec, mapped)", "DataScopeEnum.ONLY_SELF",
                "userAlias = \"creatorId\", deptAlias = \"creatorId\"");
        assertThat(serviceContent).contains("Math.min(request.getPageSize(), 100)");
        assertThat(serviceContent).doesNotContain("escapeLike(", "List<Predicate>");
        String queryContent = Files.readString(tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/internal/dao/DemoProjectQuery.java"));
        assertThat(queryContent).contains("private @Nullable UUID uuidCol", "private @Nullable String[] tags",
                "private @Nullable LocalDate birthday", "private @Nullable String status", "private Boolean deleted = false",
                "@Query(type = Query.Type.INNER_LIKE)", "@Query(blurry = ");

        String controllerContent = Files.readString(controllerFile);
        assertThat(controllerContent).doesNotContain("import org.springframework.web.bind.annotation.*;");

        String updateReqContent = Files.readString(tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/api/dto/DemoProjectUpdateRequest.java"));
        assertThat(updateReqContent).doesNotContain("@NotNull");
        assertThat(updateReqContent).contains("@Size(");

        String itContent = Files.readString(tempDir.resolve(
                "backend/src/test/java/com/lesofn/archforge/demoproject/DemoProjectIntegrationTest.java"));
        assertThat(itContent).contains("@Tag(\"slow\")");
        assertThat(controllerContent).contains("@GetMapping(\"/export\")");
        assertThat(controllerContent).contains("@PostMapping(\"/import\")");
        // the generated menu SQL seeds <tableCode>:list/add/edit/remove/export/import — the API must check them
        // (it used to check nothing: UI-only authorization), and the meta-runtime export/import honour the data scope
        for (String permission : List.of("list", "add", "edit", "remove", "export", "import")) {
            assertThat(controllerContent).contains("@SaCheckPermission(value = \"demo_project:" + permission + "\"");
        }
        assertThat(controllerContent.split("@DataPermission", -1)).hasSize(3);

        String buildGradleContent = Files.readString(buildGradleFile);
        assertThat(buildGradleContent).contains("implementation(project(\":archforge-builtin:archforge-meta-runtime\"))");

        Path migrationSql = tempDir.resolve(
                "backend/src/main/resources/db/migration/demo-project/V1__demo_project_table.sql");
        Path menuSql = tempDir.resolve(
                "backend/src/main/resources/db/migration/demo-project/V2__demo_project_menus.sql");
        assertThat(result.getFiles()).contains(migrationSql, menuSql);
        assertThat(Files.readString(migrationSql)).contains("CREATE TABLE IF NOT EXISTS \"meta_demo_project\"");
        String menuContent = Files.readString(menuSql);
        assertThat(menuContent).contains("'demo_project:list'");
        assertThat(menuContent).doesNotContain("OVERRIDING SYSTEM VALUE");
        assertThat(menuContent).contains("SELECT 1, menu_id FROM sys_menu");
        assertThat(menuContent).doesNotContain("SELECT 2, menu_id");
        assertThat(menuContent).doesNotContain("SELECT '新增', 0,");
        assertThat(menuContent).contains("SELECT '新增', 1,");
        assertThat(menuContent).doesNotContain("LIKE 'demo_project:%'");
        assertThat(tempDir.resolve(
                "backend/src/main/java/com/lesofn/archforge/demoproject/config/DemoProjectDbConfig.java"))
                .doesNotExist();

        String typesContent = Files.readString(typesTs);
        assertThat(typesContent).doesNotContain(": ,");
        assertThat(typesContent).contains("uuidCol?: string");
        assertThat(typesContent).contains("tags?: string[]");
        assertThat(typesContent).contains("export interface PageResponse<T>");
        assertThat(controllerContent).contains("PageResponse<DemoProjectResponse>");
        assertThat(Files.readString(tempDir.resolve("src/api/demo_project.ts")))
                .contains("PageResponse<DemoProjectResponse>");
        assertThat(basePagePath(tempDir)).doesNotExist();

        Path base = tempDir.resolve("backend/src/main/java/com/lesofn/archforge/demoproject");
        for (String pkg : List.of("", "api/domain", "api/dto", "api/errors", "internal/dao", "internal/service",
                "internal/web")) {
            assertThat(Files.readString(base.resolve(pkg).resolve("package-info.java"))).contains("@NullMarked");
        }
        assertThat(Files.readString(base.resolve("package-info.java")))
                .contains("@ApplicationModule(id = \"demo-project\", type = ApplicationModule.Type.CLOSED");
        assertThat(base.resolve("internal/dao/DemoProjectRepository.java")).exists();
        assertThat(base.resolve("dao")).doesNotExist();
        assertThat(entityContent).doesNotContain(".*;").contains("@SuppressWarnings(\"NullAway.Init\")");
        assertThat(Files.readString(base.resolve("api/dto/DemoProjectCreateRequest.java")))
                .contains("@SuppressWarnings(\"NullAway.Init\")");
        assertThat(Files.readString(base.resolve("api/errors/DemoProjectProjectModule.java")))
                .containsPattern("INSTANCE\\(\"ArchForge-Admin\", 1, \"[^\"]*\", [5-9][0-9]\\)");
        assertThat(tempDir.resolve("backend/src/test/java/com/lesofn/archforge/demoproject/ModuleArchitectureTest.java"))
                .exists();
        assertThat(tempDir.resolve("backend/AGENTS.md")).exists();
    }

    private static Path basePagePath(Path root) {
        return root.resolve("backend/src/main/java/com/lesofn/archforge/demoproject/api/dto/DemoProjectPageResult.java");
    }

    @Test
    void refusesDeletingProjectRootOrGitRepoOrSymlinkEscape() throws Exception {
        MetaTable table = new MetaTable();
        table.setId(2L);
        table.setTableCode("safe_item");
        table.setTableName("安全项");
        List<MetaColumn> columns = List.of(column("name", "名称", MetaColumnType.STRING, true, true));

        Path sentinel = Files.writeString(tempDir.resolve("keep.txt"), "do-not-delete");

        // 1. Output dir equal to projectRoot must be rejected before any deletion
        CodeGenOptions rootOpts = new CodeGenOptions();
        rootOpts.setProjectRoot(tempDir);
        rootOpts.setBackendOutputDir(tempDir);
        rootOpts.setFrontendOutputDir(tempDir.resolve("src/views/safe_item"));
        rootOpts.setOverwrite(true);
        assertThatThrownBy(() -> generator.generate(table, columns, rootOpts))
                .isInstanceOf(MetaTableException.class);
        assertThat(sentinel).exists();

        // 2. Output dir that is a Git repository root must be rejected
        Path repoDir = Files.createDirectories(tempDir.resolve("repo"));
        Files.createDirectories(repoDir.resolve(".git"));
        CodeGenOptions gitOpts = new CodeGenOptions();
        gitOpts.setProjectRoot(tempDir);
        gitOpts.setBackendOutputDir(repoDir);
        gitOpts.setFrontendOutputDir(tempDir.resolve("src/views/safe_item"));
        gitOpts.setOverwrite(true);
        assertThatThrownBy(() -> generator.generate(table, columns, gitOpts))
                .isInstanceOf(MetaTableException.class);
        assertThat(repoDir.resolve(".git")).exists();

        // 3. Symlink inside projectRoot pointing outside projectRoot must be rejected
        Path outside = Files.createTempDirectory("archforge-outside-");
        try {
            Path link = Files.createSymbolicLink(tempDir.resolve("escape"), outside);
            CodeGenOptions symOpts = new CodeGenOptions();
            symOpts.setProjectRoot(tempDir);
            symOpts.setBackendOutputDir(link.resolve("sub"));
            symOpts.setFrontendOutputDir(tempDir.resolve("src/views/safe_item"));
            symOpts.setOverwrite(true);
            assertThatThrownBy(() -> generator.generate(table, columns, symOpts))
                    .isInstanceOf(MetaTableException.class);
            assertThat(outside).exists();
        } finally {
            Files.deleteIfExists(outside);
        }

        // 4. overwrite=false must protect existing src/api/<tableCode>.ts
        Path apiFile = tempDir.resolve("src/api/safe_item.ts");
        Files.createDirectories(java.util.Objects.requireNonNull(apiFile.getParent()));
        Files.writeString(apiFile, "// existing api");
        CodeGenOptions noOverwriteOpts = new CodeGenOptions();
        noOverwriteOpts.setProjectRoot(tempDir);
        noOverwriteOpts.setBackendOutputDir(tempDir.resolve("backend-new"));
        noOverwriteOpts.setFrontendOutputDir(tempDir.resolve("src/views/safe_item"));
        noOverwriteOpts.setOverwrite(false);
        assertThatThrownBy(() -> generator.generate(table, columns, noOverwriteOpts))
                .isInstanceOf(MetaTableException.class);
        assertThat(Files.readString(apiFile)).isEqualTo("// existing api");
    }

    @Test
    void rejectsUnsafeBasePathAndEscapesSpecialCharactersAcrossTemplates() throws Exception {
        MetaTable table = new MetaTable();
        table.setId(3L);
        table.setTableCode("esc_order");
        table.setTableName("Order';\n\"`\\${1+1}<script>");
        List<MetaColumn> columns = List.of(
                column("title", "Title\"'\\<b>", MetaColumnType.STRING, true, true),
                column("status", "Status", MetaColumnType.ENUM, true, true,
                        new OptionItem("Opt\"'<b>", "VAL\\")));

        CodeGenOptions badPathOpts = new CodeGenOptions();
        badPathOpts.setProjectRoot(tempDir);
        badPathOpts.setBackendOutputDir(tempDir.resolve("backend-bad"));
        badPathOpts.setFrontendOutputDir(tempDir.resolve("src/views/esc_order"));
        badPathOpts.setBasePath("/generated/esc\"); System.exit(1);//");
        badPathOpts.setOverwrite(true);
        assertThatThrownBy(() -> generator.generate(table, columns, badPathOpts))
                .isInstanceOf(MetaTableException.class);

        CodeGenOptions safeOpts = new CodeGenOptions();
        safeOpts.setProjectRoot(tempDir);
        safeOpts.setBackendOutputDir(tempDir.resolve("backend-esc"));
        safeOpts.setFrontendOutputDir(tempDir.resolve("src/views/esc_order"));
        safeOpts.setBasePath("/generated/esc_order");
        safeOpts.setOverwrite(true);
        generator.generate(table, columns, safeOpts);

        String controller = Files.readString(tempDir.resolve(
                "backend-esc/src/main/java/com/lesofn/archforge/escorder/internal/web/EscOrderController.java"));
        assertThat(controller).contains("@Tag(name = \"Order';\\n\\\"`\\\\${1+1}<script>\")");

        String createReq = Files.readString(tempDir.resolve(
                "backend-esc/src/main/java/com/lesofn/archforge/escorder/api/dto/EscOrderCreateRequest.java"));
        assertThat(createReq).contains("Title\\\"'\\\\<b>不能为空");

        String menuSql = Files.readString(tempDir.resolve(
                "backend-esc/src/main/resources/db/migration/esc-order/V2__esc_order_menus.sql"));
        assertThat(menuSql.lines().findFirst().orElse("")).doesNotContain("\n");
        assertThat(menuSql).contains("SELECT 'Order''; \"`\\${1+1}<script>'");

        String hookTs = Files.readString(tempDir.resolve("src/views/esc_order/utils/hook.tsx"));
        assertThat(hookTs).contains("\\`\\\\\\${1+1}");
        assertThat(hookTs).doesNotContain("`${1+1}");

        String indexVue = Files.readString(tempDir.resolve("src/views/esc_order/index.vue"));
        assertThat(indexVue).contains("&lt;script&gt;");
        assertThat(indexVue).contains("&lt;b&gt;");
    }

    @Test
    void rejectsABasePackageOutsideTheArchforgeScanRoot() {
        MetaTable table = new MetaTable();
        table.setId(5L);
        table.setTableCode("probe_item");
        table.setTableName("探针项");
        CodeGenOptions opts = new CodeGenOptions();
        opts.setProjectRoot(tempDir);
        opts.setBackendOutputDir(tempDir.resolve("backend-probe"));
        opts.setBasePackage("com.acme.probe");

        assertThatThrownBy(() -> generator.generate(table, List.of(column("name", "名称", MetaColumnType.STRING, true,
                true)), opts))
                .isInstanceOf(MetaTableException.class)
                .hasMessageContaining("com.lesofn.archforge.");
    }

    @Test
    void supportsAuditExtensionWithImmutableColumnList() throws Exception {
        CodeGenExtensionRegistry registry = new CodeGenExtensionRegistry();
        registry.register(new com.lesofn.archforge.meta.table.api.codegen.extension.AuditColumnExtension());
        MetaTableCodeGenerator auditGenerator = new MetaTableCodeGenerator(registry);

        MetaTable table = new MetaTable();
        table.setId(4L);
        table.setTableCode("audit_item");
        table.setTableName("审计项");
        List<MetaColumn> immutableColumns = List.of(column("name", "名称", MetaColumnType.STRING, true, true));

        CodeGenOptions opts = new CodeGenOptions();
        opts.setProjectRoot(tempDir);
        opts.setBackendOutputDir(tempDir.resolve("backend-audit"));
        opts.setFrontendOutputDir(tempDir.resolve("src/views/audit_item"));
        opts.setBasePath("/generated/audit_item");
        opts.setOverwrite(true);

        GeneratedResult result = auditGenerator.generate(table, immutableColumns, opts);
        assertThat(result.getFiles()).isNotEmpty();
        assertThat(result.getFiles()).anyMatch(path -> path.endsWith("AUDIT.md"));
        assertThat(CodeGenManifest.read(tempDir, tempDir.resolve("backend-audit")).files()).containsKey("AUDIT.md");
        assertThat(immutableColumns).hasSize(1);
    }

    private MetaColumn column(String code, String name, MetaColumnType type, boolean required, boolean listVisible) {
        MetaColumn col = new MetaColumn();
        col.setColumnCode(code);
        col.setColumnName(name);
        col.setDataType(type);
        col.setRequired(required);
        col.setSearchable(true);
        col.setListVisible(listVisible);
        return col;
    }

    private MetaColumn column(String code, String name, MetaColumnType type, boolean required, boolean listVisible,
            OptionItem... options) {
        MetaColumn col = column(code, name, type, required, listVisible);
        if (options.length > 0) {
            List<OptionItem> list = new ArrayList<>();
            for (OptionItem option : options) {
                list.add(option);
            }
            col.setOptions(list);
        }
        return col;
    }

    private MetaColumn column(String code, String name, MetaColumnType type, boolean required, boolean listVisible,
            int precision, int scale) {
        MetaColumn col = column(code, name, type, required, listVisible);
        col.setPrecision(precision);
        col.setScale(scale);
        return col;
    }

    private MetaColumn arrayColumn(String code, String name, MetaColumnType type, boolean required, boolean listVisible,
            String elementType) {
        MetaColumn col = column(code, name, type, required, listVisible);
        col.setArrayElementType(elementType);
        return col;
    }

    @Test
    void selectsTheSameScopeAnchorsAsRuntimeColumnSort() throws Exception {
        MetaTable table = new MetaTable();
        table.setTableCode("scope_item");
        table.setTableName("Scope item");
        MetaColumn ownerA = column("owner_a", "Owner A", MetaColumnType.INTEGER, true, true);
        ownerA.setOwnerColumn(true);
        ownerA.setSort(20);
        MetaColumn ownerZ = column("owner_z", "Owner Z", MetaColumnType.INTEGER, true, true);
        ownerZ.setOwnerColumn(true);
        ownerZ.setSort(1);
        MetaColumn departmentA = column("department_a", "Department A", MetaColumnType.INTEGER, true, true);
        departmentA.setDepartmentColumn(true);
        departmentA.setSort(20);
        MetaColumn departmentZ = column("department_z", "Department Z", MetaColumnType.INTEGER, true, true);
        departmentZ.setDepartmentColumn(true);
        departmentZ.setSort(1);
        CodeGenOptions options = new CodeGenOptions();
        options.setProjectRoot(tempDir);
        options.setBackendOutputDir(tempDir.resolve("scope-module"));
        generator.generate(table, List.of(ownerA, departmentA, ownerZ, departmentZ), options);
        String service = Files.readString(tempDir.resolve(
                "scope-module/src/main/java/com/lesofn/archforge/scopeitem/internal/service/ScopeItemService.java"));
        assertThat(service).contains("userAlias = \"ownerZ\", deptAlias = \"departmentZ\"");
    }

}
