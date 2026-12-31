package com.lesofn.archforge.meta.table.api.codegen;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.DictionaryProvider;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateExceptionHandler;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class MetaTableCodeGenerator {

    private static final String TEMPLATE_DIR = "/templates/codegen";
    private static final String ENCODING = "UTF-8";
    private static final String MIGRATION_PATH_PREFIX = "src/main/resources/db/migration/";
    private static final java.util.regex.Pattern SAFE_TABLE_CODE = java.util.regex.Pattern.compile("^[a-z][a-z0-9_]{0,62}$");

    private final Configuration configuration;
    private final CodeGenExtensionRegistry extensionRegistry;
    private DictionaryProvider dictionaryProvider;

    public MetaTableCodeGenerator(CodeGenExtensionRegistry extensionRegistry) {
        this.extensionRegistry = extensionRegistry != null ? extensionRegistry : new CodeGenExtensionRegistry();
        this.configuration = new Configuration(Configuration.VERSION_2_3_33);
        this.configuration.setDefaultEncoding(ENCODING);
        this.configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        this.configuration.setTemplateLoader(
                new freemarker.cache.ClassTemplateLoader(MetaTableCodeGenerator.class, TEMPLATE_DIR));
    }

    @Autowired(required = false)
    public void setDictionaryProvider(DictionaryProvider dictionaryProvider) { this.dictionaryProvider = dictionaryProvider; }

    public GeneratedResult generate(MetaTable table, List<MetaColumn> columns, CodeGenOptions options)
            throws MetaTableException {
        Objects.requireNonNull(table, "MetaTable must not be null");
        Objects.requireNonNull(columns, "columns must not be null");
        Objects.requireNonNull(options, "CodeGenOptions must not be null");

        String tableCode = table.getTableCode();
        if (tableCode == null || !SAFE_TABLE_CODE.matcher(tableCode).matches()) {
            throw new MetaTableException("Invalid tableCode for code generation: " + tableCode);
        }

        Path projectRoot = requireDirectory(options.getProjectRoot(), "projectRoot");
        Path backendOutputDir = resolveOutputDir(projectRoot, options.getBackendOutputDir(), "backendOutputDir");
        validateOutputDirectory(projectRoot, backendOutputDir, "backendOutputDir");

        @Nullable
        Path frontendOutputDir = null;
        @Nullable
        Path frontendRoot = null;
        @Nullable
        Path configuredFrontendDir = options.getFrontendOutputDir();
        if (configuredFrontendDir != null) {
            Path resolvedFrontendDir = resolveOutputDir(projectRoot, configuredFrontendDir, "frontendOutputDir");
            validateOutputDirectory(projectRoot, resolvedFrontendDir, "frontendOutputDir");
            Path resolvedFrontendRoot = resolveFrontendRoot(resolvedFrontendDir, tableCode);
            if (!isWithinProjectRoot(projectRoot, resolvedFrontendRoot)) {
                throw new MetaTableException("frontendRoot must be inside project root: " + resolvedFrontendRoot);
            }
            frontendOutputDir = resolvedFrontendDir;
            frontendRoot = resolvedFrontendRoot;
        }

        if (!options.isOverwrite()) {
            checkNotEmpty(backendOutputDir);
            if (frontendOutputDir != null && frontendRoot != null) {
                checkNotEmpty(frontendOutputDir);
                checkFileNotExists(frontendRoot.resolve("src/api/" + tableCode + ".ts"));
                checkFileNotExists(frontendRoot.resolve("src/router/modules/" + tableCode + ".ts"));
            }
        }

        Map<String, Object> model = CodeGenModelFactory.buildModel(table, columns, options, extensionRegistry,
                dictionaryProvider);

        @Nullable
        Path frontendForExtensions = null;
        Map<Path, String> rendered = new LinkedHashMap<>(renderBackend(backendOutputDir, model));
        if (frontendRoot != null) {
            rendered.putAll(renderFrontend(frontendRoot, model));
            frontendForExtensions = frontendRoot;
        }

        CodeGenManifest previous = CodeGenManifest.read(projectRoot, backendOutputDir);
        Map<String, String> recorded = new TreeMap<>(previous.files());
        List<GeneratedResult.FileAction> actions = new ArrayList<>();
        List<Path> written = new ArrayList<>();
        for (Map.Entry<Path, String> file : rendered.entrySet()) {
            Path target = file.getKey().toAbsolutePath().normalize();
            if (!target.startsWith(projectRoot)) {
                throw new MetaTableException("Generated file escapes project root: " + target);
            }
            String key = manifestKey(backendOutputDir, frontendRoot, target);
            String next = CodeGenManifest.fingerprint(file.getValue());
            boolean migration = key.startsWith(MIGRATION_PATH_PREFIX);
            boolean tracked = previous.files().containsKey(key);
            GeneratedResult.Action action;
            if (!Files.exists(target)) {
                // A file the generator wrote before but the user deleted is left deleted.
                action = tracked ? GeneratedResult.Action.SKIPPED_MODIFIED : GeneratedResult.Action.CREATE;
            } else {
                String now;
                try {
                    now = CodeGenManifest.fingerprint(Files.readString(target, StandardCharsets.UTF_8));
                } catch (IOException e) {
                    throw new MetaTableException("Failed to read existing generated file: " + target, e);
                }
                if (now.equals(next)) {
                    action = GeneratedResult.Action.UNCHANGED;
                } else if (migration) {
                    // An applied migration must never change: Flyway validates checksums. Add a new V<n> file.
                    action = GeneratedResult.Action.SKIPPED_MODIFIED;
                } else if (now.equals(previous.files().get(key))) {
                    action = GeneratedResult.Action.UPDATE;
                } else {
                    action = GeneratedResult.Action.SKIPPED_MODIFIED;
                }
            }
            actions.add(new GeneratedResult.FileAction(target, action));
            boolean write = action == GeneratedResult.Action.CREATE || action == GeneratedResult.Action.UPDATE;
            if (write && !options.isDryRun()) {
                try {
                    Path parent = target.toAbsolutePath().getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.writeString(target, file.getValue(), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new MetaTableException("Failed to write generated file: " + target, e);
                }
                written.add(target);
            }
            if (action != GeneratedResult.Action.SKIPPED_MODIFIED) {
                recorded.put(key, next);
            }
        }
        Path extensionFrontend = frontendForExtensions == null ? backendOutputDir : frontendForExtensions;
        if (!options.isDryRun()) {
            extensionRegistry.postProcess(backendOutputDir, extensionFrontend, model, written);
            for (Path file : written) {
                Path normalized = file.toAbsolutePath().normalize();
                if (!normalized.startsWith(projectRoot)) {
                    throw new MetaTableException("Generated file escapes project root: " + normalized);
                }
                String key = manifestKey(backendOutputDir, frontendRoot, normalized);
                try {
                    recorded.put(key, CodeGenManifest.fingerprint(Files.readString(normalized, StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new MetaTableException("Failed to record generated file: " + file, e);
                }
            }
            String version = MetaTableCodeGenerator.class.getPackage().getImplementationVersion();
            new CodeGenManifest(version == null ? "dev" : version, recorded).write(projectRoot, backendOutputDir);
        }

        GeneratedResult result = new GeneratedResult();
        result.setBackendDir(backendOutputDir);
        result.setFrontendDir(frontendOutputDir == null ? backendOutputDir : frontendOutputDir);
        result.setFiles(written);
        result.setActions(actions);
        return result;
    }

    private static String manifestKey(Path backendOutputDir, @Nullable Path frontendRoot, Path target) {
        Path backend = backendOutputDir.toAbsolutePath().normalize();
        if (target.startsWith(backend)) {
            return backend.relativize(target).toString().replace('\\', '/');
        }
        Path frontend = Objects.requireNonNull(frontendRoot, "frontendRoot").toAbsolutePath().normalize();
        return "frontend:" + frontend.relativize(target).toString().replace('\\', '/');
    }

    private Path requireDirectory(Path path, String name) {
        if (path == null) {
            throw new MetaTableException(name + " must not be null");
        }
        return path.toAbsolutePath().normalize();
    }

    private Path resolveOutputDir(Path projectRoot, Path outputDir, String name) {
        if (outputDir == null) {
            throw new MetaTableException(name + " must not be null");
        }
        if (outputDir.isAbsolute()) {
            return outputDir.normalize();
        }
        return projectRoot.resolve(outputDir).normalize();
    }

    private void validateOutputDirectory(Path projectRoot, Path target, String name) {
        if (!isWithinProjectRoot(projectRoot, target)) {
            throw new MetaTableException(name + " must be inside project root: " + target);
        }
        Path realRoot = resolveRealOrNormalized(projectRoot);
        Path realTarget = resolveRealOrNormalized(target);
        if (realTarget.equals(realRoot)) {
            throw new MetaTableException(name + " must be a subdirectory inside project root, not project root itself: " +
                    target);
        }
        if (Files.exists(realTarget.resolve(".git"))) {
            throw new MetaTableException(name + " must not target a Git repository root: " + target);
        }
    }

    private boolean isWithinProjectRoot(Path projectRoot, Path target) {
        Path root = resolveRealOrNormalized(projectRoot);
        Path absolute = resolveRealOrNormalized(target);
        return absolute.startsWith(root);
    }

    /**
     * Resolves symlinks along the longest existing ancestor of {@code path}, then re-appends any
     * non-existent suffix segments so symlink escapes outside {@code projectRoot} are caught before
     * any directory deletion or file creation.
     */
    private static Path resolveRealOrNormalized(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        Path cursor = normalized;
        List<Path> tail = new ArrayList<>();
        while (cursor != null && !Files.exists(cursor)) {
            Path fileName = cursor.getFileName();
            if (fileName != null) {
                tail.add(fileName);
            }
            cursor = cursor.getParent();
        }
        if (cursor == null) {
            return normalized;
        }
        try {
            Path resolved = cursor.toRealPath();
            for (int i = tail.size() - 1; i >= 0; i--) {
                resolved = resolved.resolve(tail.get(i));
            }
            return resolved.normalize();
        } catch (IOException e) {
            throw new MetaTableException("Failed to resolve real path: " + path, e);
        }
    }

    private void checkFileNotExists(Path file) {
        if (Files.exists(file)) {
            throw new MetaTableException("Generated file already exists (enable overwrite to replace): " + file);
        }
    }

    private Path resolveFrontendRoot(Path frontendOutputDir, String tableCode) {
        Path normalized = frontendOutputDir.normalize();
        Path views = normalized.getParent();
        Path src = views == null ? null : views.getParent();
        if (isPathSegment(normalized, tableCode) && isPathSegment(views, "views") && isPathSegment(src, "src")) {
            Path appRoot = src == null ? null : src.getParent();
            return appRoot == null ? normalized : appRoot.normalize();
        }
        return normalized;
    }

    private boolean isPathSegment(@Nullable Path path, String segment) {
        if (path == null) {
            return false;
        }
        java.nio.file.Path fileName = path.getFileName();
        return fileName != null && fileName.toString().equals(segment);
    }

    private void checkNotEmpty(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        if (!Files.isDirectory(dir)) {
            throw new MetaTableException("Output path exists but is not a directory: " + dir);
        }
        try (Stream<Path> stream = Files.list(dir)) {
            if (stream.findAny().isPresent()) {
                throw new MetaTableException("Output directory is not empty: " + dir);
            }
        } catch (IOException e) {
            throw new MetaTableException("Failed to check output directory: " + dir, e);
        }
    }

    private Map<Path, String> renderBackend(Path backendDir, Map<String, Object> model) {
        String packageBase = Objects.requireNonNull((String) model.get("packageBase"), "packageBase");
        String entityName = (String) model.get("entityName");
        String packagePath = packageBase.replace('.', '/');

        Map<String, String> templateToPath = new LinkedHashMap<>();
        templateToPath.put("build.gradle.kts.ftl", "build.gradle.kts");
        templateToPath.put("module-agents.md.ftl", "AGENTS.md");
        templateToPath.put("entity.java.ftl", "src/main/java/" + packagePath + "/api/domain/" + entityName + ".java");
        templateToPath.put("dao.java.ftl", "src/main/java/" + packagePath + "/internal/dao/" + entityName +
                "Repository.java");
        templateToPath.put("query.java.ftl", "src/main/java/" + packagePath + "/internal/dao/" + entityName + "Query.java");
        templateToPath.put("create-request.java.ftl", "src/main/java/" + packagePath + "/api/dto/" + entityName +
                "CreateRequest.java");
        templateToPath.put("update-request.java.ftl", "src/main/java/" + packagePath + "/api/dto/" + entityName +
                "UpdateRequest.java");
        templateToPath.put("list-request.java.ftl", "src/main/java/" + packagePath + "/api/dto/" + entityName +
                "ListRequest.java");
        templateToPath.put("response.java.ftl", "src/main/java/" + packagePath + "/api/dto/" + entityName +
                "Response.java");
        templateToPath.put("page-result.java.ftl", "src/main/java/" + packagePath + "/api/dto/" + entityName +
                "PageResult.java");
        templateToPath.put("service.java.ftl", "src/main/java/" + packagePath + "/internal/service/" + entityName +
                "Service.java");
        templateToPath.put("controller.java.ftl", "src/main/java/" + packagePath + "/internal/web/" + entityName +
                "Controller.java");
        templateToPath.put("project-module.java.ftl", "src/main/java/" + packagePath + "/api/errors/" + entityName +
                "ProjectModule.java");
        templateToPath.put("error-code.java.ftl", "src/main/java/" + packagePath + "/api/errors/" + entityName +
                "ErrorCode.java");
        templateToPath.put("exception.java.ftl", "src/main/java/" + packagePath + "/api/errors/" + entityName +
                "Exception.java");
        templateToPath.put("module-architecture-test.java.ftl", "src/test/java/" + packagePath +
                "/ModuleArchitectureTest.java");
        templateToPath.put("test-application.java.ftl", "src/test/java/" + packagePath + "/GeneratedTestApplication.java");
        templateToPath.put("integration-test.java.ftl", "src/test/java/" + packagePath + "/" + entityName +
                "IntegrationTest.java");
        String moduleSlug = (String) model.get("moduleSlug");
        String tableCode = (String) model.get("tableCode");
        templateToPath.put("migration.sql.ftl",
                "src/main/resources/db/migration/" + moduleSlug + "/V1__" + tableCode + "_table.sql");
        templateToPath.put("menu.sql.ftl",
                "src/main/resources/db/migration/" + moduleSlug + "/V2__" + tableCode + "_menus.sql");

        Map<String, String> extras = extensionRegistry.extraBackendTemplates(model);
        for (Map.Entry<String, String> entry : extras.entrySet()) {
            templateToPath.put(entry.getKey(), entry.getValue());
        }

        Map<Path, String> files = new LinkedHashMap<>(renderAll(backendDir, templateToPath, model));
        files.putAll(renderPackageInfos(backendDir, model));
        return files;
    }

    private Map<Path, String> renderPackageInfos(Path backendDir, Map<String, Object> model) {
        String packageBase = Objects.requireNonNull((String) model.get("packageBase"), "packageBase");
        Map<Path, String> files = new LinkedHashMap<>();
        for (String sub : List.of("", ".api.domain", ".api.dto", ".api.errors", ".internal.dao", ".internal.service",
                ".internal.web")) {
            Map<String, Object> packageModel = new LinkedHashMap<>(model);
            packageModel.put("packageInfoPackage", packageBase + sub);
            packageModel.put("packageInfoRoot", sub.isEmpty());
            Path target = backendDir.resolve("src/main/java").resolve((packageBase + sub).replace('.', '/'))
                    .resolve("package-info.java").normalize();
            files.put(target, renderToString("package-info.java.ftl", packageModel));
        }
        return files;
    }

    private Map<Path, String> renderFrontend(Path frontendRoot, Map<String, Object> model) {
        String tableCode = (String) model.get("tableCode");
        Map<String, String> templateToPath = new LinkedHashMap<>();
        templateToPath.put("api.ts.ftl", "src/api/" + tableCode + ".ts");
        templateToPath.put("route.ts.ftl", "src/router/modules/" + tableCode + ".ts");
        templateToPath.put("types.ts.ftl", "src/views/" + tableCode + "/utils/types.ts");
        templateToPath.put("hook.tsx.ftl", "src/views/" + tableCode + "/utils/hook.tsx");
        templateToPath.put("index.vue.ftl", "src/views/" + tableCode + "/index.vue");
        templateToPath.put("form-index.vue.ftl", "src/views/" + tableCode + "/form/index.vue");

        Map<String, String> extras = extensionRegistry.extraFrontendTemplates(model);
        for (Map.Entry<String, String> entry : extras.entrySet()) {
            templateToPath.put(entry.getKey(), entry.getValue());
        }

        return renderAll(frontendRoot, templateToPath, model);
    }

    private Map<Path, String> renderAll(Path baseDir, Map<String, String> templateToPath, Map<String, Object> model) {
        Path safeBase = resolveRealOrNormalized(baseDir);
        Map<Path, String> files = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : templateToPath.entrySet()) {
            Path target = baseDir.resolve(entry.getValue()).normalize();
            Path realTarget = resolveRealOrNormalized(target);
            if (!realTarget.startsWith(safeBase)) {
                throw new MetaTableException("Generated file escapes output directory: " + entry.getValue());
            }
            files.put(target, renderToString(entry.getKey(), model));
        }
        return files;
    }

    public String renderToString(String templateName, Map<String, Object> model) {
        try {
            Template template = configuration.getTemplate(templateName);
            StringWriter writer = new StringWriter();
            template.process(model, writer);
            return writer.toString();
        } catch (IOException e) {
            throw new MetaTableException("Failed to render template to string: " + templateName, e);
        } catch (freemarker.template.TemplateException e) {
            throw new MetaTableException("Failed to process template: " + templateName, e);
        }
    }
}
