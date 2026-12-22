package com.waqas.sudanservices

import com.waqas.sudanservices.data.CatalogRefreshLogic
import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.OrderLine
import com.waqas.sudanservices.data.OrderLogic
import com.waqas.sudanservices.data.OrderStatus
import com.waqas.sudanservices.data.Provider
import com.waqas.sudanservices.data.ProviderProduct
import com.waqas.sudanservices.data.ProviderType
import com.waqas.sudanservices.data.ServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات قرار إعادة تحميل كتالوج المقدمين والأصناف وبصماته،
 * وبصمة قائمة «طلباتي» لنبضة الإبقاء حيًا كل 3 ثوانٍ.
 */
class CatalogRefreshTest {

    @Test
    fun firstLoadAlwaysRuns() {
        assertTrue(
            CatalogRefreshLogic.shouldLoad(
                nowMillis = 1_000L, lastSuccessAtMillis = 0L,
                force = false, inFlight = false
            )
        )
    }

    @Test
    fun forcedPulseBypassesIntervalButScreenEntryIsThrottled() {
        // نبضة الإبقاء حيًا كل 3 ثوانٍ قسرية فلا يخنقها حد
        // الفاصل؛ دخول الشاشات العادي مخنوق بحد 10 ثوانٍ من
        // آخر نجاح حتى لا تتكرر الجلبات عند تقارب المحفزات.
        val last = 100_000L
        assertTrue(
            CatalogRefreshLogic.shouldLoad(
                nowMillis = last + 3_000L, lastSuccessAtMillis = last,
                force = true, inFlight = false
            )
        )
        assertFalse(
            CatalogRefreshLogic.shouldLoad(
                nowMillis = last + 9_999L, lastSuccessAtMillis = last,
                force = false, inFlight = false
            )
        )
        assertTrue(
            CatalogRefreshLogic.shouldLoad(
                nowMillis = last + 10_000L, lastSuccessAtMillis = last,
                force = false, inFlight = false
            )
        )
    }

    @Test
    fun inFlightLoadIsNeverDuplicated() {
        // حتى النبضة القسرية لا تبدأ تحميلًا متزامنًا.
        assertFalse(
            CatalogRefreshLogic.shouldLoad(
                nowMillis = 1_000_000L, lastSuccessAtMillis = 0L,
                force = true, inFlight = true
            )
        )
    }

    private fun provider(
        id: String = "p1",
        open: Boolean = true,
        updatedAt: Long = 1_000L
    ): Provider = Provider(
        id = id,
        ownerId = id,
        name = "بقالة النيل",
        type = ProviderType.GROCERY,
        district = "أم درمان",
        deliveryFee = 500L,
        minOrder = 2_000L,
        open = open,
        updatedAt = updatedAt
    )

    private fun product(
        id: String = "a1",
        price: Long = 1_500L,
        available: Boolean = true,
        updatedAt: Long = 1_000L
    ): ProviderProduct = ProviderProduct(
        id = id,
        providerId = "p1",
        category = "مقاضي",
        name = "سكر",
        price = price,
        available = available,
        updatedAt = updatedAt
    )

    @Test
    fun catalogFingerprintIgnoresOrderAndTimestamps() {
        val first = CatalogRefreshLogic.fingerprint(
            listOf(provider("p1"), provider("p2")),
            listOf(product("a1"), product("a2"))
        )
        val reordered = CatalogRefreshLogic.fingerprint(
            listOf(
                provider("p2", updatedAt = 9_999L),
                provider("p1", updatedAt = 9_999L)
            ),
            listOf(
                product("a2", updatedAt = 9_999L),
                product("a1", updatedAt = 9_999L)
            )
        )
        assertEquals(first, reordered)
    }

    @Test
    fun catalogFingerprintChangesWithDisplayedData() {
        val base = CatalogRefreshLogic.fingerprint(
            listOf(provider()), listOf(product())
        )
        assertNotEquals(
            base,
            CatalogRefreshLogic.fingerprint(
                listOf(provider(open = false)), listOf(product())
            )
        )
        assertNotEquals(
            base,
            CatalogRefreshLogic.fingerprint(
                listOf(provider()), listOf(product(price = 1_600L))
            )
        )
        assertNotEquals(
            base,
            CatalogRefreshLogic.fingerprint(
                listOf(provider()), listOf(product(available = false))
            )
        )
        assertNotEquals(
            base,
            CatalogRefreshLogic.fingerprint(
                listOf(provider(), provider("p2")), listOf(product())
            )
        )
    }

    private fun order(
        status: OrderStatus = OrderStatus.PENDING,
        courierName: String = "",
        courierLat: Double = 0.0,
        updatedAt: Long = 1_000L
    ): Order = Order(
        id = "o1",
        type = ServiceType.GROCERY,
        title = "طلب بقالة النيل",
        lines = listOf(OrderLine("سكر", 1, 1_500L)),
        subtotal = 1_500L,
        deliveryFee = 500L,
        total = 2_000L,
        address = "أم درمان",
        phone = "0900000000",
        notes = "",
        createdAt = 1_700_000_000_000L,
        status = status,
        serverId = "o1",
        providerId = "p1",
        updatedAt = updatedAt,
        courierName = courierName,
        courierLat = courierLat
    )

    @Test
    fun ordersListFingerprintIgnoresCourierLocationAndTimestamps() {
        assertEquals(
            OrderLogic.listFingerprint(listOf(order())),
            OrderLogic.listFingerprint(
                listOf(order(courierLat = 15.5, updatedAt = 9_999L))
            )
        )
    }

    @Test
    fun ordersListFingerprintChangesWithDisplayedData() {
        val base = OrderLogic.listFingerprint(listOf(order()))
        assertNotEquals(
            base,
            OrderLogic.listFingerprint(
                listOf(order(status = OrderStatus.ACCEPTED))
            )
        )
        assertNotEquals(
            base,
            OrderLogic.listFingerprint(
                listOf(order(courierName = "محمد"))
            )
        )
        assertNotEquals(
            base,
            OrderLogic.listFingerprint(listOf(order(), order()))
        )
    }
}
