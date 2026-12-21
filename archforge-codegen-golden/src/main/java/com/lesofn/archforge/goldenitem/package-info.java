@NullMarked
@ApplicationModule(id = "golden-item", type = ApplicationModule.Type.CLOSED, allowedDependencies = {
        "common", "infrastructure", "meta-table::*"
})
package com.lesofn.archforge.goldenitem;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
