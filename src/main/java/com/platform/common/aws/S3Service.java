package com.platform.common.aws;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.time.Duration;
import java.util.UUID;

@Service
@Slf4j
public class S3Service {

    private final S3Client s3Client;
    private final S3Presigner presigner;

    @Value("${aws.s3.bucket}")
    private String bucket;

    @Value("${aws.s3.presigned-url-expiry-minutes:10}")
    private int presignedUrlExpiryMinutes;

    @Value("${aws.region:ap-south-1}")
    private String region;

    public S3Service() {
        this.s3Client = S3Client.builder()
                .region(Region.AP_SOUTH_1)
                .build();
        this.presigner = S3Presigner.builder()
                .region(Region.AP_SOUTH_1)
                .build();
    }

    /**
     * Generates a presigned PUT URL for direct client-to-S3 photo upload.
     * Returns the object key (stored encrypted in the profile) and the presigned URL.
     */
    public PresignResult generatePhotoUploadUrl(UUID userId, String contentType) {
        String objectKey = "photos/" + userId + "/" + UUID.randomUUID() + toExtension(contentType);

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .build();

        PresignedPutObjectRequest presignedRequest = presigner.presignPutObject(
                PutObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(presignedUrlExpiryMinutes))
                        .putObjectRequest(putRequest)
                        .build()
        );

        return new PresignResult(presignedRequest.url().toString(), objectKey);
    }

    public void deleteObject(String objectKey) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    .build());
        } catch (Exception e) {
            log.warn("Failed to delete S3 object key={}", objectKey, e);
        }
    }

    private String toExtension(String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> ".jpg";
            case "image/png"  -> ".png";
            case "image/webp" -> ".webp";
            default           -> ".jpg";
        };
    }

    public record PresignResult(String presignedUrl, String objectKey) {}
}
