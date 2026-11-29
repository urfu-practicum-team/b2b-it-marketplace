package ru.urfu.marketplace.files.access.service;

import java.util.UUID;

public interface FileAccessPolicy {
    boolean canRead(UUID requester, FileAccessContext file);
}
