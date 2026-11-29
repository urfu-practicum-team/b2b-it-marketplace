package ru.urfu.marketplace.users.identity.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.identity.entity.UserAccount;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserAccount, UUID> {

    @Query("select account from UserAccount account where lower(account.email) = lower(:email)")
    Optional<UserAccount> findByEmail(String email);
}
