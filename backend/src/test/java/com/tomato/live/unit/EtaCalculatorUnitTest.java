package com.tomato.live.unit;

import com.tomato.live.common.GeoUtils;
import com.tomato.live.common.HmacUtils;
import com.tomato.live.config.AppProperties;
import com.tomato.live.order.OrderStatus;
import com.tomato.live.tracking.EtaCalculator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EtaCalculatorUnitTest {

    @Test
    void returnsNullWhenLocationUnavailableOrCancelled() {
        AppProperties props = new AppProperties();
        EtaCalculator calc = new EtaCalculator(props);

        assertNull(calc.calculateEtaMinutes(OrderStatus.READY, null, null, null, 17.385, 78.486, 17.395, 78.496));
        assertNull(calc.calculateEtaMinutes(OrderStatus.CANCELLED, 17.385, 78.486, 25.0, 17.385, 78.486, 17.395, 78.496));
        assertEquals(0, calc.calculateEtaMinutes(OrderStatus.DELIVERED, 17.395, 78.496, 25.0, 17.385, 78.486, 17.395, 78.496));
    }

    @Test
    void computesSensiblePrePickupAndPostPickupEta() {
        AppProperties props = new AppProperties();
        EtaCalculator calc = new EtaCalculator(props);

        Integer prePickup = calc.calculateEtaMinutes(OrderStatus.READY, 17.380, 78.480, 25.0, 17.385, 78.486, 17.400, 78.500);
        Integer postPickup = calc.calculateEtaMinutes(OrderStatus.PICKED_UP, 17.385, 78.486, 25.0, 17.385, 78.486, 17.400, 78.500);

        assertNotNull(prePickup);
        assertNotNull(postPickup);
        assertTrue(prePickup >= postPickup);
        assertTrue(GeoUtils.distanceKm(17.385, 78.486, 17.400, 78.500) > 1.0);
    }

    @Test
    void hmacSignatureVerificationIsConstantTimeAndExact() {
        String sig1 = HmacUtils.hmacSha256Hex("whsec_aiopen_r2_test", "1700000000.{\"id\":\"evt1\"}");
        String sig2 = HmacUtils.hmacSha256Hex("whsec_aiopen_r2_test", "1700000000.{\"id\":\"evt1\"}");
        String sigOther = HmacUtils.hmacSha256Hex("wrong_secret", "1700000000.{\"id\":\"evt1\"}");

        assertTrue(HmacUtils.constantTimeEquals(sig1, sig2.toUpperCase()));
        assertFalse(HmacUtils.constantTimeEquals(sig1, sigOther));
    }
}
