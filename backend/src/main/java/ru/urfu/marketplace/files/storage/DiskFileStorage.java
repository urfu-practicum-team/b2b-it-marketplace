package ru.urfu.marketplace.files.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

@Component
public class DiskFileStorage implements FileStorage {
    private final Path directory;

    public DiskFileStorage(@Value("${marketplace.portfolio.directory:./data/portfolio}") Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    private Path resolve(String key) {
        var path = directory.resolve(key).normalize();
        if (!path.startsWith(directory)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return path;
    }

    @Override
    public long write(String key, InputStream source) throws IOException {
        Path target = resolve(key);
        Files.createDirectories(target.getParent());
        var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW);
        try (output) {
            return source.transferTo(output);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @Override
    public Optional<Resource> read(String key) {
        var resource = new FileSystemResource(resolve(key));
        return resource.isReadable() ? Optional.of(resource) : Optional.empty();
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(resolve(key));
    }
}
