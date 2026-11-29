package ru.urfu.marketplace.users.profiles.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.urfu.marketplace.users.profiles.entity.Skill;

import java.util.List;

public interface SkillRepository extends JpaRepository<Skill, Short> {
    List<Skill> findAllByOrderByName();
    List<Skill> findByCategoryOrderByName(String category);
}
