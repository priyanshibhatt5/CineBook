package com.cinebook.show;

import com.cinebook.theatre.SeatCategory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.show")
public record ShowProperties(
        int turnaroundBufferMinutes,
        int defaultBookingOpenDaysBefore,
        int defaultBookingCloseMinutesBefore,
        String defaultCurrency,
        BigDecimal defaultRegularPrice,
        BigDecimal defaultPremiumPrice,
        BigDecimal defaultReclinerPrice
) {
    public BigDecimal defaultPriceFor(SeatCategory category) {
        BigDecimal raw = switch (category) {
            case REGULAR -> defaultRegularPrice;
            case PREMIUM -> defaultPremiumPrice;
            case RECLINER -> defaultReclinerPrice;
        };
        return raw.setScale(2, RoundingMode.HALF_UP);
    }
}
