package ru.urfu.marketplace.users.verification.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.files.access.service.FileService;
import ru.urfu.marketplace.users.profiles.entity.ExecutorProfile;
import ru.urfu.marketplace.users.profiles.repository.ExecutorProfileRepository;
import ru.urfu.marketplace.users.profiles.service.PortfolioService;
import ru.urfu.marketplace.users.verification.checks.InnChecksum;
import ru.urfu.marketplace.users.verification.checks.VerificationReview;
import ru.urfu.marketplace.users.verification.dto.VerificationApplicant;
import ru.urfu.marketplace.users.verification.dto.VerificationDecisionInput;
import ru.urfu.marketplace.users.verification.dto.VerificationPage;
import ru.urfu.marketplace.users.verification.dto.VerificationRequestInput;
import ru.urfu.marketplace.users.verification.dto.VerificationResponse;
import ru.urfu.marketplace.users.verification.entity.RequestStatus;
import ru.urfu.marketplace.users.verification.entity.VerificationRequest;
import ru.urfu.marketplace.users.verification.event.VerificationDecided;
import ru.urfu.marketplace.users.verification.repository.VerificationRequestRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class VerificationService {
    private final VerificationRequestRepository requests;
    private final ExecutorProfileRepository profiles;
    private final PortfolioService portfolio;
    private final FileService files;
    private final VerificationReview review;
    private final ApplicationEventPublisher events;

    public VerificationService(VerificationRequestRepository requests, ExecutorProfileRepository profiles,
                               PortfolioService portfolio, FileService files,
                               VerificationReview review, ApplicationEventPublisher events) {
        this.requests = requests;
        this.profiles = profiles;
        this.portfolio = portfolio;
        this.files = files;
        this.review = review;
        this.events = events;
    }

    @Transactional
    @PreAuthorize("hasRole('EXECUTOR') and #executor == principal.id")
    public VerificationResponse submit(UUID executor, VerificationRequestInput input) {
        var submittedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        var profile = lockProfile(executor);
        if (!profile.beginVerification()) {
            throw new VerificationException(HttpStatus.CONFLICT, "ALREADY_EXISTS",
                    "Заявка уже на проверке или профиль подтверждён.");
        }
        var works = portfolio.list(executor);
        validate(input, works.isEmpty());

        var documents = new HashMap<UUID, FileMeta>();
        documents.put(input.passportFileId(), files.requireDocument(executor, input.passportFileId(), "PASSPORT"));
        if (input.innFileId() != null) {
            documents.put(input.innFileId(), files.requireDocument(executor, input.innFileId(), "INN_DOC"));
        }

        var request = new VerificationRequest(executor, input, works.size(), submittedAt);
        return requests.save(request).response(applicant(executor), documents, works);
    }

    private void validate(VerificationRequestInput input, boolean emptyPortfolio) {
        var errors = new ArrayList<String>();
        if (input.passportFileId() == null) {
            errors.add("Прикрепите паспорт.");
        }
        if (input.inn() == null || input.inn().isBlank()) {
            errors.add("Укажите ИНН.");
        } else if (!InnChecksum.valid(input.inn())) {
            errors.add("Проверьте ИНН. Нужны 12 цифр с верной контрольной суммой.");
        }
        if (emptyPortfolio) {
            errors.add("Добавьте хотя бы одну работу в портфолио.");
        }
        if (!errors.isEmpty()) {
            throw VerificationException.invalid(String.join(" ", errors));
        }
    }

    @PreAuthorize("hasRole('EXECUTOR') and #executor == principal.id")
    public List<VerificationResponse> history(UUID executor) {
        return responses(requests.findByExecutorIdOrderBySubmittedAtDescIdDesc(executor));
    }

    @PreAuthorize("hasRole('ADMIN')")
    public VerificationPage queue(RequestStatus status, int page, int size) {
        var pagination = PageRequest.of(page, size, Sort.by("submittedAt", "id"));
        var result = status == null ? requests.findAll(pagination) : requests.findByStatus(status, pagination);
        return new VerificationPage(page, size, result.getTotalElements(), result.getTotalPages(),
                responses(result.getContent()));
    }

    private List<VerificationResponse> responses(List<VerificationRequest> items) {
        var documents = files.documents(items.stream().flatMap(VerificationRequest::documentIds).toList());
        var ids = items.stream().map(VerificationRequest::executorId).distinct().toList();
        var applicants = requests.applicants(ids).stream().collect(Collectors.toMap(VerificationApplicant::id, a -> a));
        return items.stream().map(item -> item.response(applicants.get(item.executorId()), documents, null)).toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    public VerificationResponse detail(UUID id) {
        var request = requests.findById(id).orElseThrow(this::notFound);
        var executor = request.executorId();
        return request.response(applicant(executor), files.documents(request.documentIds().toList()), portfolio.list(executor));
    }

    private VerificationApplicant applicant(UUID executor) {
        return requests.applicants(List.of(executor)).stream().findFirst().orElseThrow(this::notFound);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN') and #reviewer == principal.id")
    public VerificationResponse decide(UUID reviewer, UUID id, boolean approve, VerificationDecisionInput input) {
        var request = requests.findRequestById(id).orElseThrow(this::notFound);
        if (request.executorId().equals(reviewer)) {
            throw new VerificationException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Нельзя проверить свою заявку.");
        }
        if (request.status() != RequestStatus.PENDING) {
            throw new VerificationException(HttpStatus.CONFLICT, "INVALID_STATUS", "Заявка уже рассмотрена.");
        }
        if (input.checks() == null) {
            throw VerificationException.invalid("Укажите результаты проверки.");
        }
        var documents = files.documents(request.documentIds().toList());
        var current = request.response(applicant(request.executorId()), documents, portfolio.list(request.executorId()));
        var checks = review.evaluate(current, input.checks());
        if (!checks.complete()) {
            throw VerificationException.invalid("Проверьте паспорт, ИНН и портфолио.");
        }
        if (approve != checks.allPassed()) {
            throw VerificationException.invalid(approve
                    ? "Для одобрения нужны три успешные проверки."
                    : "Для отказа отметьте, какая проверка не пройдена.");
        }
        String reason = approve || input.reason() == null ? null : input.reason().strip();
        if (!approve && (reason == null || reason.length() < 5)) {
            throw VerificationException.invalid("Укажите причину отказа длиной от 5 символов.");
        }

        var profile = lockProfile(request.executorId());
        var reviewedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        request.decide(reviewer, checks, reason, reviewedAt);
        profile.finishVerification(approve, reviewedAt);
        events.publishEvent(new VerificationDecided(id, request.executorId(), request.status(), reviewedAt));
        return request.response(current.executor(), documents, current.portfolio());
    }

    private ExecutorProfile lockProfile(UUID executor) {
        return profiles.findByUserId(executor).orElseThrow(() ->
                new VerificationException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Профиль исполнителя не найден."));
    }

    private VerificationException notFound() {
        return new VerificationException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Заявка не найдена.");
    }
}
