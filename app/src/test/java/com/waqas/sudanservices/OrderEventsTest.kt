package com.waqas.sudanservices

import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.OrderEventKind
import com.waqas.sudanservices.data.OrderEventLogic
import com.waqas.sudanservices.data.OrderLine
import com.waqas.sudanservices.data.OrderLogic
import com.waqas.sudanservices.data.OrderStatus
import com.waqas.sudanservices.data.ServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات منطق كشف أحداث الطلبات النقي لنبضة الإبقاء حيًا
 * كل 3 ثوانٍ والإشعارات الاختيارية: أول تحميل بلا أحداث،
 * تغير الحالة، إسناد المندوب، التسليم حدثًا واحدًا، ومنع
 * التكرار ببصمات orderId+status+courierId المعروفة.
 */
class OrderEventsTest {

    private fun order(
        serverId: String = "o1",
        status: OrderStatus = OrderStatus.PENDING,
        courierId: String = "",
        courierName: String = "",
        courierLat: Double = 0.0,
        updatedAt: Long = 1_000L
    ): Order = Order(
        id = serverId.ifBlank { "local1" },
        type = ServiceType.GROCERY,
        title = "بقالة النيل",
        lines = listOf(OrderLine("سكر", 1, 1_500L)),
        subtotal = 1_500L,
        deliveryFee = 500L,
        total = 2_000L,
        address = "أم درمان",
        phone = "0900000000",
        notes = "",
        createdAt = 1_700_000_000_000L,
        status = status,
        serverId = serverId,
        providerId = "p1",
        updatedAt = updatedAt,
        courierId = courierId,
        courierName = courierName,
        courierLat = courierLat
    )

    @Test
    fun firstLoadSeedsOldDataWithoutEvents() {
        val old = listOf(
            order(status = OrderStatus.DELIVERED, courierId = "c1"),
            order(serverId = "o2", status = OrderStatus.PREPARING)
        )
        val detection = OrderEventLogic.detect(null, old, emptySet())
        assertTrue(detection.events.isEmpty())
        assertEquals(OrderEventLogic.snapshot(old), detection.knownFingerprints)
        // والجلب التالي بالحالات نفسها لا أحداث فيه أيضًا.
        val again = OrderEventLogic.detect(
            old, old, detection.knownFingerprints
        )
        assertTrue(again.events.isEmpty())
    }

    @Test
    fun statusChangeIsOneEventWithFingerprint() {
        val before = listOf(order(status = OrderStatus.PENDING))
        val known = OrderEventLogic.snapshot(before)
        val after = listOf(order(status = OrderStatus.ACCEPTED))
        val detection = OrderEventLogic.detect(before, after, known)
        assertEquals(1, detection.events.size)
        val event = detection.events.single()
        assertEquals(OrderEventKind.STATUS_CHANGED, event.kind)
        assertEquals(OrderStatus.ACCEPTED, event.status)
        assertEquals("o1|accepted|", event.fingerprint)
        assertTrue(event.fingerprint in detection.knownFingerprints)
    }

    @Test
    fun courierAssignmentWithoutStatusChangeIsEvent() {
        val before = listOf(order(status = OrderStatus.READY))
        val after = listOf(
            order(
                status = OrderStatus.READY,
                courierId = "c1", courierName = "محمد"
            )
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        val event = detection.events.single()
        assertEquals(OrderEventKind.COURIER_ASSIGNED, event.kind)
        assertEquals("o1|ready|c1", event.fingerprint)
        val (title, body) = OrderEventLogic.message(event)
        assertTrue(title.contains("مندوب"))
        assertTrue(body.contains("محمد"))
    }

    @Test
    fun courierChangeToAnotherCourierIsEvent() {
        val before = listOf(
            order(status = OrderStatus.ON_THE_WAY, courierId = "c1")
        )
        val after = listOf(
            order(
                status = OrderStatus.ON_THE_WAY,
                courierId = "c2", courierName = "علي"
            )
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        assertEquals(
            OrderEventKind.COURIER_ASSIGNED,
            detection.events.single().kind
        )
    }

    @Test
    fun deliveryIsSingleDeliveredEvent() {
        val before = listOf(
            order(status = OrderStatus.ON_THE_WAY, courierId = "c1")
        )
        val after = listOf(
            order(
                status = OrderStatus.DELIVERED,
                courierId = "c1", courierName = "محمد"
            )
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        assertEquals(1, detection.events.size)
        assertEquals(OrderEventKind.DELIVERED, detection.events.single().kind)
        assertTrue(
            OrderEventLogic.message(detection.events.single()).first
                .contains("تسليم")
        )
    }

    @Test
    fun knownFingerprintNeverRepeats() {
        val pending = listOf(order(status = OrderStatus.PENDING))
        val accepted = listOf(order(status = OrderStatus.ACCEPTED))
        var known = OrderEventLogic.snapshot(pending)
        val first = OrderEventLogic.detect(pending, accepted, known)
        assertEquals(1, first.events.size)
        known = first.knownFingerprints
        // الحالة نفسها في نبضات لاحقة: لا حدث.
        assertTrue(OrderEventLogic.detect(accepted, accepted, known).events.isEmpty())
        // وحتى لو عادت الحالة ثم تقدمت من جديد، البصمة معروفة.
        val back = OrderEventLogic.detect(accepted, pending, known)
        assertTrue(back.events.isEmpty())
        val again = OrderEventLogic.detect(
            pending, accepted, back.knownFingerprints
        )
        assertTrue(again.events.isEmpty())
    }

    @Test
    fun unchangedAndCourierMovementOnlyAreNotEvents() {
        val before = listOf(
            order(
                status = OrderStatus.ON_THE_WAY, courierId = "c1",
                courierLat = 15.50, updatedAt = 1_000L
            )
        )
        val after = listOf(
            order(
                status = OrderStatus.ON_THE_WAY, courierId = "c1",
                courierLat = 15.51, updatedAt = 9_999L
            )
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        assertTrue(detection.events.isEmpty())
    }

    @Test
    fun newlyAppearingAndLocalOrdersAreSeededSilently() {
        val before = listOf(order(status = OrderStatus.PENDING))
        val after = listOf(
            order(status = OrderStatus.PENDING),
            // ظهر أول مرة مسلّمًا (من جهاز آخر): بذر بلا إشعار.
            order(serverId = "o9", status = OrderStatus.DELIVERED),
            // تجريبي محلي بلا معرّف خادم: خارج الأحداث أصلًا.
            order(serverId = "", status = OrderStatus.PREPARING)
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        assertTrue(detection.events.isEmpty())
        assertTrue("o9|delivered|" in detection.knownFingerprints)
        assertTrue(detection.knownFingerprints.none { it.startsWith("local1") })
    }

    @Test
    fun multipleOrdersEachGetTheirOwnEvent() {
        val before = listOf(
            order(status = OrderStatus.PENDING),
            order(serverId = "o2", status = OrderStatus.PREPARING),
            order(serverId = "o3", status = OrderStatus.READY)
        )
        val after = listOf(
            order(status = OrderStatus.ACCEPTED),
            order(serverId = "o2", status = OrderStatus.PREPARING),
            order(
                serverId = "o3", status = OrderStatus.READY,
                courierId = "c7", courierName = "خالد"
            )
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        assertEquals(2, detection.events.size)
        assertEquals(
            setOf("o1", "o3"),
            detection.events.map { it.orderId }.toSet()
        )
    }

    @Test
    fun cancelledStatusMessageIsClear() {
        val before = listOf(order(status = OrderStatus.PENDING))
        val after = listOf(order(status = OrderStatus.CANCELLED))
        val event = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        ).events.single()
        assertEquals(OrderEventKind.STATUS_CHANGED, event.kind)
        assertTrue(OrderEventLogic.message(event).first.contains("أُلغي"))
    }

    @Test
    fun detailFingerprintTracksDisplayedTrackingData() {
        val base = order(status = OrderStatus.ON_THE_WAY, courierId = "c1")
        // طابع تحديث وحده لا يعيد رسم شاشة التتبع.
        assertEquals(
            OrderLogic.detailFingerprint(base),
            OrderLogic.detailFingerprint(
                order(
                    status = OrderStatus.ON_THE_WAY, courierId = "c1",
                    updatedAt = 9_999L
                )
            )
        )
        // موقع المندوب الحي والحالة يغيرانها.
        assertNotEquals(
            OrderLogic.detailFingerprint(base),
            OrderLogic.detailFingerprint(
                order(
                    status = OrderStatus.ON_THE_WAY, courierId = "c1",
                    courierLat = 15.5
                )
            )
        )
        assertNotEquals(
            OrderLogic.detailFingerprint(base),
            OrderLogic.detailFingerprint(
                order(status = OrderStatus.DELIVERED, courierId = "c1")
            )
        )
    }
}
