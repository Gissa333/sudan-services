package com.waqas.sudanservices

import com.waqas.sudanservices.data.Pricing
import com.waqas.sudanservices.data.SchoolPlan
import com.waqas.sudanservices.data.TripDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PricingTest {

    @Test
    fun weeklyBothDirectionsFiveDays() {
        // 2500 × 5 أيام × مشوارين = 25,000
        val price = Pricing.schoolEstimate(
            SchoolPlan.WEEKLY, TripDirection.BOTH, 5, 1.0
        )
        assertEquals(25_000L, price)
    }

    @Test
    fun oneDirectionIsHalfOfBoth() {
        val both = Pricing.schoolEstimate(SchoolPlan.WEEKLY, TripDirection.BOTH, 5, 1.0)
        val oneWay = Pricing.schoolEstimate(SchoolPlan.WEEKLY, TripDirection.TO_SCHOOL, 5, 1.0)
        assertEquals(both / 2, oneWay)
    }

    @Test
    fun monthlyHasSubscriptionDiscount() {
        val weekly = Pricing.schoolEstimate(SchoolPlan.WEEKLY, TripDirection.BOTH, 5, 1.0)
        val monthly = Pricing.schoolEstimate(SchoolPlan.MONTHLY, TripDirection.BOTH, 5, 1.0)
        // الشهري أقل من أربعة أسابيع وثلث بسعر الأسبوعي بسبب خصم 10%.
        assertTrue(monthly < weekly * 4.33)
        assertTrue(monthly > weekly * 3)
    }

    @Test
    fun distanceFactorRaisesPrice() {
        val near = Pricing.schoolEstimate(SchoolPlan.MONTHLY, TripDirection.BOTH, 5, 1.0)
        val far = Pricing.schoolEstimate(SchoolPlan.MONTHLY, TripDirection.BOTH, 5, 1.8)
        assertTrue(far > near)
    }

    @Test
    fun daysAreClampedAndPriceRounded() {
        val price = Pricing.schoolEstimate(SchoolPlan.WEEKLY, TripDirection.BOTH, 99, 1.4)
        assertEquals(0L, price % 500L)
        assertTrue(price >= 500L)
    }

    @Test
    fun formatSdgGroupsThousands() {
        assertEquals("12,500 ج.س", Pricing.formatSdg(12_500))
        assertEquals("500 ج.س", Pricing.formatSdg(500))
    }
}
