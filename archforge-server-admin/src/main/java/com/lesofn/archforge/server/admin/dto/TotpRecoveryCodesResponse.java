package com.lesofn.archforge.server.admin.dto;

import java.util.List;

/** Returned only by confirmation or rotation; the server retains hashes only. */
public record TotpRecoveryCodesResponse(List<String> recoveryCodes) {
}
