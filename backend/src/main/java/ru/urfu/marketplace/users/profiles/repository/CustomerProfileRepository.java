package ru.urfu.marketplace.users.profiles.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.profiles.dto.CustomerSummary;
import ru.urfu.marketplace.users.profiles.entity.CustomerProfile;

import java.util.UUID;
import java.util.List;

public interface CustomerProfileRepository extends JpaRepository<CustomerProfile, UUID> {
    @Query("""
            select new ru.urfu.marketplace.users.profiles.dto.CustomerSummary(u.id, u.fullName, p.companyName, p.companyWebsite)
            from UserAccount u left join CustomerProfile p on p.userId = u.id where u.id in :userIds
            """)
    List<CustomerSummary> summaries(List<UUID> userIds);
}
