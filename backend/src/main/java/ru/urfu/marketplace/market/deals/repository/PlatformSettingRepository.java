package ru.urfu.marketplace.market.deals.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.urfu.marketplace.market.deals.entity.PlatformSetting;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {
}
