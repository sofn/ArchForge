package com.lesofn.archforge.meta.table.api.codegen;

import java.nio.file.Path;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
@SuppressWarnings("NullAway.Init")
public class CodeGenOptions {
    private Path projectRoot;
    private Path backendOutputDir;
    private @Nullable Path frontendOutputDir;
    private @Nullable String basePath;
    private boolean overwrite;
    /** Base package of the generated module; default com.lesofn.archforge.&lt;tableCode without separators&gt;. */
    private @Nullable String basePackage;
    /** Error-code module number, 1..99 (docs/specs/error-codes.md); default 50 + hash(tableCode) % 50. */
    private @Nullable Integer errorModuleCode;
    /** Render the plan without writing any file. */
    private boolean dryRun;
}
