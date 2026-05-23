package com.platform.profile.dto;

public record PhotoUploadResponse(String presignedUrl, String objectKey) {}
