package com.lesofn.archforge.server.admin.dto;

public record TotpSetupResponse(String enrollmentId, String secret, String otpauthUri, int expiresIn) {
}
