package ru.urfu.marketplace.users.profiles.service;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.files.access.service.FileAccessContext;
import ru.urfu.marketplace.files.access.service.FileAccessPolicy;

import java.util.UUID;

@Component
public class PortfolioFileAccess implements FileAccessPolicy {
    @Override
    public boolean canRead(UUID requester, FileAccessContext file) {
        return "PORTFOLIO".equals(file.purpose())
                && (requester.equals(file.ownerId()) || file.portfolioItemId() != null);
    }
}
