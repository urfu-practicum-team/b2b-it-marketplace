package ru.urfu.marketplace.market.deals.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.market.deals.dto.CommissionSetting;
import ru.urfu.marketplace.market.deals.entity.PlatformSetting;
import ru.urfu.marketplace.market.deals.repository.PlatformSettingRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Service
public class CommissionService {
    static final String KEY = "commission_rate_percent";
    private static final BigDecimal MIN = new BigDecimal("10");
    private static final BigDecimal MAX = new BigDecimal("15");

    private final PlatformSettingRepository settings;

    public CommissionService(PlatformSettingRepository settings) {
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public CommissionSetting current() {
        var setting = settings.findById(KEY).orElseThrow(() -> new IllegalStateException("Не задана ставка комиссии."));
        return view(setting);
    }

    @Transactional(readOnly = true)
    public BigDecimal currentRate() {
        return current().ratePercent();
    }

    @Transactional
    public CommissionSetting update(UUID adminId, BigDecimal ratePercent) {
        var rate = ratePercent.stripTrailingZeros();
        if (rate.scale() > 2) {
            throw new CommissionRejected(HttpStatus.BAD_REQUEST, "COMMISSION_OUT_OF_RANGE",
                    "Ставка комиссии задаётся с точностью до сотых процента.");
        }
        if (rate.compareTo(MIN) < 0 || rate.compareTo(MAX) > 0) {
            throw new CommissionRejected(HttpStatus.BAD_REQUEST, "COMMISSION_OUT_OF_RANGE",
                    "Ставка комиссии должна быть от 10 до 15 процентов.");
        }
        var value = rate.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        var setting = settings.findById(KEY).orElse(null);
        if (setting == null) {
            setting = settings.save(new PlatformSetting(KEY, value, adminId));
        } else {
            setting.change(value, adminId);
        }
        return view(setting);
    }

    private CommissionSetting view(PlatformSetting setting) {
        return new CommissionSetting(new BigDecimal(setting.getValue()).setScale(2, RoundingMode.UNNECESSARY), setting.getUpdatedAt());
    }
}
