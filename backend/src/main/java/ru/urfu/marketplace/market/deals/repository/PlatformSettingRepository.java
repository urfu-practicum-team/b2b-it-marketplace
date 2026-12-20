package ru.urfu.marketplace.market.deals.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.market.deals.entity.PlatformSetting;

import java.math.BigDecimal;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {
    @Query(value = "select platform_commission(:amount, :rate)", nativeQuery = true)
    BigDecimal commission(BigDecimal amount, BigDecimal rate);
}
