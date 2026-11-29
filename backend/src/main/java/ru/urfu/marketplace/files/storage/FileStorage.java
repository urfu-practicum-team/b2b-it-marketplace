package ru.urfu.marketplace.files.storage;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

public interface FileStorage {
    long write(String key, InputStream source) throws IOException;
    Optional<Resource> read(String key);
    void delete(String key) throws IOException;
}
