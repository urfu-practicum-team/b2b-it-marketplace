package ru.urfu.marketplace.users.verification.service;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.files.access.service.FileAccessContext;
import ru.urfu.marketplace.files.access.service.FileAccessPolicy;

import java.util.UUID;

@Component
public class VerificationDocumentAccess implements FileAccessPolicy {
    @Override
    public boolean canRead(UUID requester, FileAccessContext file) {
        return ("PASSPORT".equals(file.purpose()) || "INN_DOC".equals(file.purpose()))
                && (file.admin() || requester.equals(file.ownerId()));
    }
}
