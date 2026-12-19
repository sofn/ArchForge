package com.lesofn.archforge.infrastructure.file;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

class S3FileStorageServiceTest {

    @Test
    void createsBucketWhenHeadBucketThrowsNoSuchBucket() {
        S3Client client = mock(S3Client.class);
        when(client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(NoSuchBucketException.builder().message("missing").statusCode(404).build());

        new S3FileStorageService(client, "archforge");

        verify(client).createBucket(any(CreateBucketRequest.class));
    }

    @Test
    void createsBucketWhenHeadBucketReturns404S3Exception() {
        S3Client client = mock(S3Client.class);
        when(client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(S3Exception.builder().message("not found").statusCode(404).build());

        new S3FileStorageService(client, "archforge");

        verify(client).createBucket(any(CreateBucketRequest.class));
    }

    @Test
    void rethrowsAuthFailureWithoutAttemptingCreateBucket() {
        S3Client client = mock(S3Client.class);
        when(client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(S3Exception.builder().message("Access Denied").statusCode(403).build());

        assertThrows(S3Exception.class, () -> new S3FileStorageService(client, "archforge"));

        verify(client, never()).createBucket(any(CreateBucketRequest.class));
    }

    @Test
    void rethrowsNetworkFailureWithoutAttemptingCreateBucket() {
        S3Client client = mock(S3Client.class);
        when(client.headBucket(any(HeadBucketRequest.class)))
                .thenThrow(SdkClientException.create("connection refused"));

        assertThrows(SdkClientException.class, () -> new S3FileStorageService(client, "archforge"));

        verify(client, never()).createBucket(any(CreateBucketRequest.class));
    }
}
