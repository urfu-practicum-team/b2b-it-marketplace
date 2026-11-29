package ru.urfu.marketplace.users.profiles.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import ru.urfu.marketplace.users.profiles.dto.SkillResponse;

@Entity
@Table(name = "skills")
public class Skill {
    @Id
    private short id;
    private String name;
    private String category;

    public short getId() {
        return id;
    }

    public SkillResponse toResponse() {
        return new SkillResponse(id, name, category);
    }
}
