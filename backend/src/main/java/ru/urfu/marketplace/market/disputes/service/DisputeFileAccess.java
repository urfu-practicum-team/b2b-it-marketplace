package ru.urfu.marketplace.market.disputes.service;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.files.access.service.FileAccessContext;
import ru.urfu.marketplace.files.access.service.FileAccessPolicy;
import ru.urfu.marketplace.market.disputes.repository.DisputeRepository;

import java.util.UUID;

@Component
public class DisputeFileAccess implements FileAccessPolicy {
    private final DisputeRepository disputes;

    public DisputeFileAccess(DisputeRepository disputes) {
        this.disputes = disputes;
    }

    @Override
    public boolean canRead(UUID requester, FileAccessContext file) {
        return "DISPUTE".equals(file.purpose()) && (requester.equals(file.ownerId())
                || file.disputeId() != null && (file.admin() || disputes.countParticipant(requester, file.disputeId()) > 0));
    }
}
