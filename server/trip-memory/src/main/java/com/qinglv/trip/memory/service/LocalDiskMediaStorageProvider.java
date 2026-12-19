package com.qinglv.trip.memory.service;

import com.qinglv.trip.common.storage.MediaArchiveGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;

@Service
public class LocalDiskMediaStorageProvider implements MediaStorageProvider, MediaArchiveGateway {

    @Value("${trip.media.storage-dir:./data/media}")
    private String storageDir;

    /**
     * Optional CDN / OSS public prefix (e.g. "https://cdn.qinglv.app").
     * When blank, returns server-relative path "/api/v1/media/{fileName}".
     */
    @Value("${trip.media.public-base-url:}")
    private String publicBaseUrl;

    @Override
    public StoredObject store(byte[] bytes, String ext) throws IOException {
        Path dir = Paths.get(storageDir).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Files.write(dir.resolve(fileName), bytes);
        String base = publicBaseUrl == null ? "" : publicBaseUrl.trim().replaceAll("/+$", "");
        String url = base.isEmpty() ? ("/api/v1/media/" + fileName) : (base + "/api/v1/media/" + fileName);
        return new StoredObject(fileName, url);
    }

    @Override
    public Optional<byte[]> load(String fileName) throws IOException {
        Path file = Paths.get(storageDir).toAbsolutePath().normalize().resolve(fileName);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        return Optional.of(Files.readAllBytes(file));
    }

    @Override
    public String archiveImageBytes(byte[] bytes, String ext) throws IOException {
        return store(bytes, ext).url();
    }
}
