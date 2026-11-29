package ru.urfu.marketplace.users.identity.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.identity.entity.UserAccount;
import ru.urfu.marketplace.users.identity.entity.UserStatus;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserAccount, UUID> {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select account from UserAccount account where lower(account.email) = lower(:email)")
    Optional<UserAccount> findByEmail(String email);

    @Modifying
    @Query("update UserAccount u set u.passwordHash = :hash where u.id = :id and u.passwordHash <> :hash")
    int updatePasswordHash(UUID id, String hash);

    @Modifying
    @Query("update UserAccount u set u.status = :status where u.id = :id and u.status <> :status")
    int updateStatus(UUID id, UserStatus status);
}
