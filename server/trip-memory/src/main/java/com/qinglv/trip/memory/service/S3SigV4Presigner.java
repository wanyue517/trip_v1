package com.qinglv.trip.memory.service;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Zero-dependency AWS Signature V4 Presigned URL generator for S3-compatible storage
 * (AWS S3, Cloudflare R2, MinIO, Aliyun OSS S3, Tencent COS S3, Qiniu Kodo S3).
 */
@Component
public class S3SigV4Presigner {

    private static final DateTimeFormatter AMZ_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_STAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    public String presignUrl(String httpMethod,
                             String endpoint,
                             String region,
                             String bucket,
                             String objectKey,
                             String accessKey,
                             String secretKey,
                             int expiresSeconds) {
        String cleanEndpoint = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        String cleanKey = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;
        String effectiveRegion = (region == null || region.isBlank()) ? "us-east-1" : region.trim();

        URI uri = URI.create(cleanEndpoint);
        String host = uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
        String encodedPath = "/" + encodePathSegment(bucket) + "/" + Arrays.stream(cleanKey.split("/"))
                .map(this::encodePathSegment)
                .collect(Collectors.joining("/"));

        Instant now = Instant.now();
        String amzDate = AMZ_DATE_FMT.format(now);
        String dateStamp = DATE_STAMP_FMT.format(now);
        String credentialScope = dateStamp + "/" + effectiveRegion + "/s3/aws4_request";

        String canonicalQuery = "X-Amz-Algorithm=AWS4-HMAC-SHA256"
                + "&X-Amz-Credential=" + urlEncode(accessKey + "/" + credentialScope)
                + "&X-Amz-Date=" + amzDate
                + "&X-Amz-Expires=" + Math.max(60, Math.min(expiresSeconds, 3600))
                + "&X-Amz-SignedHeaders=host";

        String canonicalHeaders = "host:" + host + "\n";
        String canonicalRequest = httpMethod.toUpperCase() + "\n"
                + encodedPath + "\n"
                + canonicalQuery + "\n"
                + canonicalHeaders + "\n"
                + "host\n"
                + "UNSIGNED-PAYLOAD";

        String stringToSign = "AWS4-HMAC-SHA256\n"
                + amzDate + "\n"
                + credentialScope + "\n"
                + sha256Hex(canonicalRequest);

        byte[] signingKey = getSignatureKey(secretKey, dateStamp, effectiveRegion, "s3");
        String signature = hex(hmacSha256(signingKey, stringToSign));

        return cleanEndpoint + encodedPath + "?" + canonicalQuery + "&X-Amz-Signature=" + signature;
    }

    private byte[] getSignatureKey(String key, String dateStamp, String regionName, String serviceName) {
        byte[] kSecret = ("AWS4" + key).getBytes(StandardCharsets.UTF_8);
        byte[] kDate = hmacSha256(kSecret, dateStamp);
        byte[] kRegion = hmacSha256(kDate, regionName);
        byte[] kService = hmacSha256(kRegion, serviceName);
        return hmacSha256(kService, "aws4_request");
    }

    private byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 signing failed", ex);
        }
    }

    private String sha256Hex(String data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 failed", ex);
        }
    }

    private String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private String encodePathSegment(String s) {
        return urlEncode(s);
    }

    private String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }
}
