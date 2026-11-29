package ru.urfu.marketplace.users.profiles.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillInput;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillResponse;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.entity.CustomerProfile;
import ru.urfu.marketplace.users.profiles.entity.ExecutorSkill;
import ru.urfu.marketplace.users.profiles.entity.Skill;
import ru.urfu.marketplace.users.profiles.repository.CustomerProfileRepository;
import ru.urfu.marketplace.users.profiles.repository.ExecutorProfileRepository;
import ru.urfu.marketplace.users.profiles.repository.SkillRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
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
