<#if packageInfoRoot>
@NullMarked
@ApplicationModule(id = "${moduleId}", type = ApplicationModule.Type.CLOSED, allowedDependencies = {
        "common", "infrastructure", "meta-table::*"
})
package ${packageInfoPackage};

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
<#else>
@NullMarked
package ${packageInfoPackage};

import org.jspecify.annotations.NullMarked;
</#if>
