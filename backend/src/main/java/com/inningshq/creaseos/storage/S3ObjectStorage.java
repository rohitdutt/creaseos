package com.inningshq.creaseos.storage;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** AWS SDK v2 client configured by env vars for Cloudflare R2 (or MinIO locally via path-style endpoint). */
public class S3ObjectStorage implements ObjectStorage {

	private final S3Client client;
	private final S3Presigner presigner;
	private final String bucket;

	public S3ObjectStorage(StorageProperties p) {
		var creds = StaticCredentialsProvider.create(AwsBasicCredentials.create(p.accessKey(), p.secretKey()));
		var s3conf = S3Configuration.builder().pathStyleAccessEnabled(p.pathStyleOrDefault()).build();
		Region region = Region.of(p.regionOrDefault());
		var cb = S3Client.builder().credentialsProvider(creds).region(region).serviceConfiguration(s3conf);
		var pb = S3Presigner.builder().credentialsProvider(creds).region(region).serviceConfiguration(s3conf);
		if (p.endpoint() != null && !p.endpoint().isBlank()) {
			cb.endpointOverride(URI.create(p.endpoint()));
			pb.endpointOverride(URI.create(p.endpoint()));
		}
		this.client = cb.build();
		this.presigner = pb.build();
		this.bucket = p.bucket();
	}

	@Override
	public PresignedUpload presignPut(String key, String contentType, long contentLength, Duration ttl) {
		PutObjectRequest put = PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType)
				.contentLength(contentLength).build();
		var presigned = presigner.presignPutObject(r -> r.signatureDuration(ttl).putObjectRequest(put));
		return new PresignedUpload(presigned.url().toString(), "PUT", Map.of("Content-Type", contentType));
	}

	@Override
	public String presignGet(String key, Duration ttl) {
		GetObjectRequest get = GetObjectRequest.builder().bucket(bucket).key(key).build();
		return presigner.presignGetObject(r -> r.signatureDuration(ttl).getObjectRequest(get)).url().toString();
	}

	@Override
	public boolean exists(String key) {
		try {
			client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
			return true;
		} catch (NoSuchKeyException e) {
			return false;
		} catch (S3Exception e) {
			if (e.statusCode() == 404) {
				return false;
			}
			throw e;
		}
	}
}
