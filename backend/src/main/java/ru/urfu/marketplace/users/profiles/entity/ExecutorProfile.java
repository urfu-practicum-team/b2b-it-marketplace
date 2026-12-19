package ru.urfu.marketplace.users.profiles.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSummary;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "executor_profiles")
public class ExecutorProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    private String headline;
    private String bio;
    private BigDecimal hourlyRate;
    private Short experienceYears;
    private boolean isStudent;
    private String university;

    @Enumerated(EnumType.STRING)
    private Availability availability = Availability.AVAILABLE;

    @Column(insertable = false)
    private String verificationStatus;
    @Column(insertable = false)
    private Instant verifiedAt;
    @Column(insertable = false, updatable = false)
    private BigDecimal ratingAvg;
    @Column(insertable = false, updatable = false)
    private int ratingCount;
    @Column(insertable = false, updatable = false)
    private int completedDeals;

    @Column(insertable = false)
    private Instant updatedAt;

    @ElementCollection
    @BatchSize(size = 100)
    @CollectionTable(name = "executor_skills", joinColumns = @JoinColumn(name = "executor_id"))
    @OrderBy("position")
    private List<ExecutorSkill> skills = new ArrayList<>();

    protected ExecutorProfile() {}

    public ExecutorProfile(UUID userId, String displayName) {
        this.userId = userId;
        this.displayName = displayName;
    }

    public boolean beginVerification() {
        if (!"NOT_VERIFIED".equals(verificationStatus) && !"REJECTED".equals(verificationStatus)) {
            return false;
        }
        verificationStatus = "PENDING";
        updatedAt = Instant.now();
        return true;
    }

    public void finishVerification(boolean approved, Instant reviewedAt) {
        verificationStatus = approved ? "VERIFIED" : "REJECTED";
        verifiedAt = approved ? reviewedAt : null;
        updatedAt = reviewedAt;
    }

    public void update(ExecutorProfileUpdate update) {
        displayName = update.displayName();
        headline = update.headline();
        bio = update.bio();
        hourlyRate = update.hourlyRate();
        experienceYears = update.experienceYears();
        isStudent = update.isStudent();
        university = update.university();
        availability = update.availability() == null ? Availability.AVAILABLE : update.availability();
        updatedAt = Instant.now();
    }

    public void replaceSkills(List<ExecutorSkill> replacement) {
        skills.clear();
        skills.addAll(replacement);
        updatedAt = Instant.now();
    }

    public List<ExecutorSkillResponse> skillResponses() {
        return skills.stream().map(ExecutorSkill::toResponse).toList();
    }

    public ExecutorSummary toSummary() {
        var topSkills = skillResponses().stream().map(ExecutorSkillResponse::skill).toList();
        return new ExecutorSummary(userId, displayName, headline, hourlyRate, experienceYears, verificationStatus, ratingAvg,
                ratingCount, completedDeals, availability, isStudent, topSkills);
    }

    public ExecutorProfileResponse toResponse(List<ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse> portfolio) {
        var qualifications = skillResponses();
        var topSkills = qualifications.stream().map(ExecutorSkillResponse::skill).toList();
        return new ExecutorProfileResponse(userId, displayName, headline, bio, hourlyRate,
                experienceYears, availability, isStudent, university, verificationStatus, verifiedAt,
                ratingAvg, ratingCount, completedDeals, topSkills, qualifications, portfolio);
    }
}
