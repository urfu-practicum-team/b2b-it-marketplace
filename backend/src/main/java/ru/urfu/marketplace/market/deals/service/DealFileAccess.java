package ru.urfu.marketplace.market.deals.service;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.files.access.service.FileAccessContext;
import ru.urfu.marketplace.files.access.service.FileAccessPolicy;
import ru.urfu.marketplace.market.deals.repository.DealSubmissionRepository;
import ru.urfu.marketplace.market.disputes.repository.DisputeRepository;

import java.util.UUID;

/** Файлы результата доступны участникам сделки и администратору при споре. */
@Component
public class DealFileAccess implements FileAccessPolicy {
    private final DealSubmissionRepository submissions;
    private final DisputeRepository disputes;

    public DealFileAccess(DealSubmissionRepository submissions, DisputeRepository disputes) {
        this.disputes = disputes;
        this.submissions = submissions;
    }

    @Override
    public boolean canRead(UUID requester, FileAccessContext file) {
        return "DELIVERABLE".equals(file.purpose())
                && (requester.equals(file.ownerId()) || file.submissionId() != null
                && (submissions.countParticipant(requester, file.submissionId()) > 0
                || file.admin() && disputes.countForSubmission(file.submissionId()) > 0));
    }
}
