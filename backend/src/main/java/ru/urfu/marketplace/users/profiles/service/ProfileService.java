package ru.urfu.marketplace.users.profiles.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.CustomerSummary;
import ru.urfu.marketplace.users.profiles.dto.ExecutorPage;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSummary;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorRating;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillInput;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillResponse;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.entity.CustomerProfile;
import ru.urfu.marketplace.users.profiles.entity.ExecutorProfile;
import ru.urfu.marketplace.users.profiles.entity.ExecutorSkill;
import ru.urfu.marketplace.users.profiles.entity.Skill;
import ru.urfu.marketplace.users.profiles.entity.SkillLevel;
import ru.urfu.marketplace.users.profiles.repository.CustomerProfileRepository;
import ru.urfu.marketplace.users.profiles.repository.ExecutorProfileRepository;
import ru.urfu.marketplace.users.profiles.repository.SkillRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProfileService {
    private final CustomerProfileRepository customers;
    private final ExecutorProfileRepository executors;
    private final SkillRepository skills;
    private final PortfolioService portfolio;

    ProfileService(CustomerProfileRepository customers, ExecutorProfileRepository executors, SkillRepository skills,
                   PortfolioService portfolio) {
        this.portfolio = portfolio;
        this.customers = customers;
        this.executors = executors;
        this.skills = skills;
    }

    public CustomerProfileResponse customer(UUID userId) {
        return findCustomer(userId).toResponse();
    }

    public Map<UUID, CustomerSummary> customerSummaries(List<UUID> ids) {
        return customers.summaries(ids).stream().collect(Collectors.toMap(CustomerSummary::userId, Function.identity()));
    }

    @Transactional
    public CustomerProfileResponse updateCustomer(UUID userId, CustomerProfileUpdate update) {
        var profile = findCustomer(userId);
        profile.update(update);
        return profile.toResponse();
    }

    private CustomerProfile findCustomer(UUID userId) {
        return customers.findById(userId).orElseThrow(ProfileNotFound::new);
    }

    public ExecutorProfileResponse executor(UUID userId) {
        return executors.findById(userId).orElseThrow(ProfileNotFound::new).toResponse(portfolio.list(userId));
    }

    public Map<UUID, ExecutorSummary> executorSummaries(List<UUID> userIds) {
        return executors.findAllById(userIds).stream().map(ExecutorProfile::toSummary)
                .collect(Collectors.toMap(ExecutorSummary::userId, Function.identity()));
    }

    public boolean isVerified(UUID executorId) {
        return executors.existsByUserIdAndVerificationStatus(executorId, "VERIFIED");
    }

    public ExecutorPage catalog(Set<Short> skillIds, Map<Short, SkillLevel> minimumLevels,
                                Short minExperienceYears, BigDecimal maxHourlyRate, BigDecimal minRating,
                                boolean verifiedOnly, int page, int size) {
        var sort = Sort.by(Sort.Order.desc("ratingAvg"), Sort.Order.asc("userId"));
        var junior = new HashSet<Short>();
        var middle = new HashSet<Short>();
        var senior = new HashSet<Short>();
        for (short id : skillIds) {
            switch (minimumLevels.getOrDefault(id, SkillLevel.JUNIOR)) {
                case JUNIOR -> junior.add(id);
                case MIDDLE -> middle.add(id);
                case SENIOR -> senior.add(id);
            }
        }
        var result = executors.catalog(junior, middle, senior, skillIds.size(), minExperienceYears,
                maxHourlyRate, minRating, verifiedOnly, PageRequest.of(page, size, sort));
        return new ExecutorPage(page, size, result.getTotalElements(), result.getTotalPages(),
                result.stream().map(ExecutorProfile::toSummary).toList());
    }

    @Transactional
    public void updateRating(UUID executorId, Supplier<ExecutorRating> calculation) {
        executors.findByUserId(executorId).orElseThrow(ProfileNotFound::new);
        var rating = calculation.get();
        executors.updateRating(executorId, rating.average(), rating.count());
    }

    @Transactional
    public ExecutorProfileResponse updateExecutor(UUID userId, ExecutorProfileUpdate update) {
        var profile = executors.findByUserId(userId).orElseThrow(ProfileNotFound::new);
        profile.update(update);
        return profile.toResponse(portfolio.list(userId));
    }

    public List<SkillResponse> skills(String category) {
        var result = category == null ? skills.findAllByOrderByName() : skills.findByCategoryOrderByName(category);
        return result.stream().map(Skill::toResponse).toList();
    }

    @Transactional
    public List<ExecutorSkillResponse> replaceSkills(UUID userId, List<ExecutorSkillInput> input) {
        var profile = executors.findByUserId(userId).orElseThrow(ProfileNotFound::new);
        var ids = input.stream().map(ExecutorSkillInput::skillId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new InvalidSkills("Каждый навык можно выбрать только один раз.");
        }
        var known = skills.findAllById(ids).stream().collect(Collectors.toMap(Skill::getId, Function.identity()));
        if (known.size() != ids.size()) {
            throw new InvalidSkills("Выберите навыки из справочника.");
        }
        var replacement = new ArrayList<ExecutorSkill>(input.size());
        for (var item : input) {
            replacement.add(new ExecutorSkill(known.get(item.skillId()), item.level(), item.yearsExperience(),
                    replacement.size()));
        }
        profile.replaceSkills(replacement);
        return profile.skillResponses();
    }
}
