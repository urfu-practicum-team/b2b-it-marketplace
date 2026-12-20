package ru.urfu.marketplace.market.deals.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.market.deals.dto.NdaResponse;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "nda_agreements")
public class NdaAgreement {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(updatable = false)
    private UUID dealId;
    @Column(updatable = false)
    private String templateVersion;
    @Column(updatable = false)
    private String renderedBody;
    @Column(updatable = false)
    private Instant createdAt;
    private String status;
    private Instant decidedAt;

    protected NdaAgreement() {}

    public NdaAgreement(UUID dealId, String templateVersion, String renderedBody, Instant now) {
        this.dealId = dealId;
        this.templateVersion = templateVersion;
        this.renderedBody = renderedBody;
        createdAt = now.truncatedTo(ChronoUnit.MICROS);
        status = "SENT";
    }

    public boolean decide(String decision) {
        if (!"SENT".equals(status)) {
            return false;
        }
        status = decision;
        decidedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return true;
    }

    public NdaResponse response() {
        return new NdaResponse(id, dealId, templateVersion, renderedBody, status, createdAt, decidedAt);
    }
}
