package com.lesofn.archforge.goldenitem.api.errors;

import com.lesofn.archforge.common.error.api.ProjectModule;
import lombok.Getter;

@Getter
public enum GoldenItemProjectModule implements ProjectModule {
    INSTANCE("ArchForge-Admin", 1, "Golden item", 99);

    private final String projectName;
    private final int projectCode;
    private final String moduleName;
    private final int moduleCode;

    GoldenItemProjectModule(String projectName, int projectCode, String moduleName, int moduleCode) {
        this.projectName = projectName;
        this.projectCode = projectCode;
        this.moduleName = moduleName;
        this.moduleCode = moduleCode;
    }
}
