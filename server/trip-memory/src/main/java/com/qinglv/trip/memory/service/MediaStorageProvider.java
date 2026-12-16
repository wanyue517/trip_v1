package com.qinglv.trip.memory.service;

import java.io.IOException;
import java.util.Optional;

/**
 * Pluggable media storage abstraction.
 * Default implementation uses local disk ({@link LocalDiskMediaStorageProvider});
 * swap to Aliyun OSS / Tencent COS / MinIO by registering another bean without changing business tables or APIs.
 */
public interface MediaStorageProvider {

    record StoredObject(String fileName, String url) {}

    StoredObject store(byte[] bytes, String ext) throws IOException;

    Optional<byte[]> load(String fileName) throws IOException;
}
