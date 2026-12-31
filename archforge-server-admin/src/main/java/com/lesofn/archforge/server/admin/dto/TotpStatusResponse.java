package com.lesofn.archforge.server.admin.dto;

public record TotpStatusResponse(boolean available, boolean enabled, int recoveryCodeCount) {
}
