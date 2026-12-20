package ru.urfu.marketplace.market.deals.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.market.deals.dto.CommissionPreview;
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
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");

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

    @Transactional(readOnly = true)
    public CommissionPreview preview(BigDecimal amount) {
        if (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new CommissionRejected(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Сумма должна быть больше нуля, не больше 999 999 999 999,99 и указана с точностью до копеек.");
        }
        var value = amount.setScale(2, RoundingMode.UNNECESSARY);
        var rate = currentRate();
        var fee = settings.commission(value, rate).setScale(2, RoundingMode.UNNECESSARY);
        return new CommissionPreview(rate, value, fee, value.subtract(fee));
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
