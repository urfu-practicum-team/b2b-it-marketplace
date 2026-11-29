package ru.urfu.marketplace.users.profiles.entity;

import jakarta.persistence.Embeddable;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import ru.urfu.marketplace.users.profiles.dto.ExecutorSkillResponse;

@Embeddable
public class ExecutorSkill {
    @ManyToOne(optional = false)
    @JoinColumn(name = "skill_id")
    private Skill skill;

    @Column(name = "sort_position", nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    private SkillLevel level;

    private Short yearsExperience;

    protected ExecutorSkill() {}

    public ExecutorSkill(Skill skill, SkillLevel level, Short yearsExperience, int position) {
        this.skill = skill;
        this.position = position;
        this.level = level == null ? SkillLevel.MIDDLE : level;
        this.yearsExperience = yearsExperience;
    }

    public ExecutorSkillResponse toResponse() {
        return new ExecutorSkillResponse(skill.toResponse(), level, yearsExperience);
    }
}
