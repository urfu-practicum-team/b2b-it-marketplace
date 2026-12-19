package ru.urfu.marketplace.market.deals.service;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.files.access.service.FileAccessContext;
import ru.urfu.marketplace.files.access.service.FileAccessPolicy;
import ru.urfu.marketplace.market.deals.repository.DealSubmissionRepository;

import java.util.UUID;

/** Файлы результата доступны участникам сделки. */
@Component
public class DealFileAccess implements FileAccessPolicy {
    private final DealSubmissionRepository submissions;

    public DealFileAccess(DealSubmissionRepository submissions) {
        this.submissions = submissions;
    }

    @Override
    public boolean canRead(UUID requester, FileAccessContext file) {
        return "DELIVERABLE".equals(file.purpose())
                && (requester.equals(file.ownerId()) || file.submissionId() != null
                && submissions.countParticipant(requester, file.submissionId()) > 0);
    }
}
