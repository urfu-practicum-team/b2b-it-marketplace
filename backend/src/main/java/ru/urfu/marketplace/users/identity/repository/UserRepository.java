package ru.urfu.marketplace.users.identity.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.identity.entity.UserAccount;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserAccount, UUID> {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select account from UserAccount account where lower(account.email) = lower(:email)")
    Optional<UserAccount> findByEmail(String email);
}
