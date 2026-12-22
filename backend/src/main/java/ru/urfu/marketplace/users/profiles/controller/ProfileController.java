package ru.urfu.marketplace.users.profiles.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import ru.urfu.marketplace.common.error.ApiError;
import ru.urfu.marketplace.common.error.FieldError;
import ru.urfu.marketplace.users.identity.service.CurrentUser;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.CustomerProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorPage;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileResponse;
import ru.urfu.marketplace.users.profiles.dto.ExecutorProfileUpdate;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillInput;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillResponse;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;
import ru.urfu.marketplace.users.profiles.entity.SkillLevel;
import ru.urfu.marketplace.users.profiles.service.InvalidSkills;
import ru.urfu.marketplace.users.profiles.service.ProfileNotFound;
import ru.urfu.marketplace.users.profiles.service.ProfileService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ProfileController {
    private final ProfileService profiles;

    public ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/customers/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public CustomerProfileResponse customer(@AuthenticationPrincipal CurrentUser user) {
        return profiles.customer(user.id());
    }

    @PutMapping("/customers/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public CustomerProfileResponse updateCustomer(@AuthenticationPrincipal CurrentUser user,
                                                 @Valid @RequestBody CustomerProfileUpdate request) {
        return profiles.updateCustomer(user.id(), request);
    }

    @GetMapping("/executors/me")
    @PreAuthorize("hasRole('EXECUTOR')")
    public ExecutorProfileResponse executor(@AuthenticationPrincipal CurrentUser user) {
        return profiles.executor(user.id());
    }

    @GetMapping("/executors")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ExecutorPage catalog(@RequestParam(defaultValue = "") Set<Short> skillIds,
                                @RequestParam(defaultValue = "") List<String> skillLevels,
                                @RequestParam(required = false) @Min(0) @Max(60) Short minExperienceYears,
                                @RequestParam(required = false) @Min(0) @Digits(integer = 8, fraction = 2) BigDecimal maxHourlyRate,
                                @RequestParam(required = false) @Min(0) @Max(5) @Digits(integer = 1, fraction = 1) BigDecimal minRating,
                                @RequestParam(defaultValue = "false") boolean verifiedOnly,
                                @RequestParam(defaultValue = "0") @Min(0) int page,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return profiles.catalog(skillIds, minimumLevels(skillIds, skillLevels), minExperienceYears, maxHourlyRate,
                minRating, verifiedOnly, page, size);
    }

    private Map<Short, SkillLevel> minimumLevels(Set<Short> skillIds, List<String> filters) {
        var levels = new HashMap<Short, SkillLevel>();
        for (String filter : filters) {
            var pair = filter.split(":", -1);
            if (pair.length != 2) {
                throw new InvalidSkills("Укажите ID навыка и минимальный уровень через двоеточие.");
            }
            try {
                short id = Short.parseShort(pair[0]);
                var level = SkillLevel.valueOf(pair[1]);
                if (!skillIds.contains(id) || levels.putIfAbsent(id, level) != null) {
                    throw new InvalidSkills("Уровень можно указать один раз для каждого выбранного навыка.");
                }
            } catch (IllegalArgumentException ex) {
                throw new InvalidSkills("Проверьте ID навыка и минимальный уровень.");
            }
        }
        return levels;
    }

    @GetMapping("/executors/{executorId}")
    public ExecutorProfileResponse publicExecutor(@PathVariable UUID executorId) {
        return profiles.executor(executorId);
    }

    @PutMapping("/executors/me")
    @PreAuthorize("hasRole('EXECUTOR')")
    public ExecutorProfileResponse updateExecutor(@AuthenticationPrincipal CurrentUser user,
                                                 @Valid @RequestBody ExecutorProfileUpdate request) {
        return profiles.updateExecutor(user.id(), request);
    }

    @GetMapping("/skills")
    public List<SkillResponse> skills(@RequestParam(required = false) String category) {
        return profiles.skills(category);
    }

    @PutMapping("/executors/me/skills")
    @PreAuthorize("hasRole('EXECUTOR')")
    public List<ExecutorSkillResponse> replaceSkills(@AuthenticationPrincipal CurrentUser user,
                                  @RequestBody @NotNull List<@NotNull @Valid ExecutorSkillInput> skills) {
        return profiles.replaceSkills(user.id(), skills);
    }

    @ExceptionHandler(ProfileNotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ApiError notFound() {
        return new ApiError("NOT_FOUND", "Профиль не найден.", Instant.now(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidFields(MethodArgumentNotValidException error) {
        var fields = error.getBindingResult().getFieldErrors().stream()
                .map(field -> new FieldError(field.getField(), field.getDefaultMessage())).toList();
        return new ApiError("VALIDATION_ERROR", "Проверьте поля профиля.", Instant.now(), fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HandlerMethodValidationException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidRequest() {
        return new ApiError("VALIDATION_ERROR", "Проверьте значения в форме.", Instant.now(), List.of());
    }

    @ExceptionHandler(InvalidSkills.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ApiError invalidSkills(InvalidSkills error) {
        return new ApiError("VALIDATION_ERROR", error.getMessage(), Instant.now(), List.of());
    }
}
