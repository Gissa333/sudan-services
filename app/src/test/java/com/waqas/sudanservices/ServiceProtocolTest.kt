package com.waqas.sudanservices

import com.waqas.sudanservices.data.AgreementType
import com.waqas.sudanservices.data.ClientProtocolAction
import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.OrderEventKind
import com.waqas.sudanservices.data.OrderEventLogic
import com.waqas.sudanservices.data.OrderLine
import com.waqas.sudanservices.data.OrderStatus
import com.waqas.sudanservices.data.ProtocolServiceType
import com.waqas.sudanservices.data.ProtocolStage
import com.waqas.sudanservices.data.Provider
import com.waqas.sudanservices.data.ProviderType
import com.waqas.sudanservices.data.ServiceProtocolLogic
import com.waqas.sudanservices.data.ServiceType
import com.waqas.sudanservices.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * أقسام الخدمات وبروتوكول كل قسم داخل الطلب الموحد: قيم
 * حرفية، مراحل كل قسم وحده، قرارات العميل المنتظرة، حقول
 * اختيارية يقرأها القديم فارغة، وأحداث إشعار الانتقالات.
 */
class ServiceProtocolTest {

    private fun order(
        serviceType: String = "",
        protocolStage: String = "",
        type: ServiceType = ServiceType.GROCERY,
        providerType: String = "",
        status: OrderStatus = OrderStatus.PENDING,
        confirmedPrice: Long = 0L,
        substituteNote: String = "",
        serverId: String = "doc-1"
    ): Order = Order(
        id = "ORD-1",
        type = type,
        title = "مقدم",
        lines = listOf(OrderLine("صنف", 1, 1_000L)),
        subtotal = 1_000L,
        deliveryFee = 500L,
        total = 1_500L,
        address = "الحي",
        phone = "0912345678",
        notes = "",
        createdAt = 1_000L,
        status = status,
        serverId = serverId,
        providerId = "provider-1",
        providerType = providerType,
        serviceType = serviceType,
        protocolStage = protocolStage,
        confirmedPrice = confirmedPrice,
        substituteNote = substituteNote
    )

    @Test
    fun protocolValuesAreExact() {
        assertEquals(
            listOf(
                "restaurant", "grocery", "pharmacy",
                "school_transport", "other"
            ),
            ProtocolServiceType.values().map { it.serverValue }
        )
        assertEquals(
            listOf(
                "requested", "agreement_offered", "agreement_active",
                "trip_ready", "trip_picked_up", "trip_delivered",
                "returning", "completed", "cancelled",
                "availability_check", "price_confirmed",
                "substitution_offered", "substitution_approved",
                "preparing", "ready", "picked_up", "on_the_way",
                "delivered"
            ),
            ProtocolStage.values().map { it.serverValue }
        )
        assertEquals(
            listOf("daily", "weekly", "monthly"),
            AgreementType.values().map { it.serverValue }
        )
    }

    @Test
    fun sectionDerivesFromServiceTypeThenProviderThenLegacyType() {
        assertEquals(
            ProtocolServiceType.SCHOOL_TRANSPORT,
            ServiceProtocolLogic.sectionOf(
                order(serviceType = "school_transport", type = ServiceType.OTHER)
            )
        )
        // طلب قديم بلا serviceType: من نوع المقدم.
        assertEquals(
            ProtocolServiceType.PHARMACY,
            ServiceProtocolLogic.sectionOf(
                order(providerType = "pharmacy", type = ServiceType.OTHER)
            )
        )
        // أقدم من ذلك: من نوع الطلب المحلي.
        assertEquals(
            ProtocolServiceType.RESTAURANT,
            ServiceProtocolLogic.sectionOf(order(type = ServiceType.RESTAURANT))
        )
        assertEquals(
            ProtocolServiceType.OTHER,
            ServiceProtocolLogic.sectionOf(order(type = ServiceType.PARCEL))
        )
    }

    @Test
    fun eachSectionFiltersItsOrdersAndProvidersOnly() {
        val orders = listOf(
            order(serviceType = "restaurant"),
            order(serviceType = "grocery"),
            order(serviceType = "pharmacy"),
            order(serviceType = "school_transport")
        )
        ProtocolServiceType.values().take(4).forEach { section ->
            val filtered = ServiceProtocolLogic.ordersInSection(orders, section)
            assertEquals(1, filtered.size)
            assertEquals(section.serverValue, filtered.single().serviceType)
        }
        val providers = ProviderType.values().mapIndexed { index, type ->
            Provider(id = "p$index", ownerId = "p$index", name = "مقدم", type = type)
        }
        assertEquals(
            listOf(ProviderType.SCHOOL_TRANSPORT),
            ServiceProtocolLogic.providersInSection(
                providers, ProtocolServiceType.SCHOOL_TRANSPORT
            ).map { it.type }
        )
    }

    @Test
    fun schoolStagesAreAgreementAndTripOnly() {
        val stages = ServiceProtocolLogic.stagesFor(
            order(
                serviceType = "school_transport",
                protocolStage = "trip_picked_up",
                type = ServiceType.SCHOOL_TRANSPORT,
                status = OrderStatus.ACCEPTED
            )
        )
        assertEquals(
            listOf(
                "requested", "agreement_offered", "agreement_active",
                "trip_ready", "trip_picked_up", "trip_delivered",
                "returning", "completed"
            ),
            stages.map { it.stage.serverValue }
        )
        assertTrue(stages.single { it.current }.stage == ProtocolStage.TRIP_PICKED_UP)
        assertTrue(stages.take(5).all { it.reached })
        assertFalse(stages.last().reached)
    }

    @Test
    fun pharmacyAndGroceryStagesShowSubstitutionOnlyWhenOffered() {
        val pharmacy = ServiceProtocolLogic.stagesFor(
            order(serviceType = "pharmacy", protocolStage = "availability_check")
        ).map { it.stage.serverValue }
        assertEquals(
            listOf(
                "availability_check", "price_confirmed", "preparing",
                "ready", "picked_up", "on_the_way", "delivered"
            ),
            pharmacy
        )
        val grocery = ServiceProtocolLogic.stagesFor(
            order(
                serviceType = "grocery",
                protocolStage = "substitution_offered",
                substituteNote = "بديل"
            )
        ).map { it.stage.serverValue }
        assertEquals(
            listOf(
                "requested", "substitution_offered",
                "substitution_approved", "preparing", "ready",
                "picked_up", "on_the_way", "delivered"
            ),
            grocery
        )
        val restaurant = ServiceProtocolLogic.stagesFor(
            order(serviceType = "restaurant", protocolStage = "preparing")
        ).map { it.stage.serverValue }
        assertFalse(restaurant.any { it.contains("substitution") })
        assertFalse(restaurant.any { it.contains("agreement") })
    }

    @Test
    fun clientActionWaitsOnlyAtDecisionStages() {
        assertEquals(
            ClientProtocolAction.CONFIRM_AGREEMENT,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "school_transport",
                    protocolStage = "agreement_offered"
                )
            )
        )
        assertEquals(
            ClientProtocolAction.NONE,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "school_transport",
                    protocolStage = "agreement_active",
                    status = OrderStatus.ACCEPTED
                )
            )
        )
        // سعر الصيدلية: لا قرار قبل سعر مؤكد موجب.
        assertEquals(
            ClientProtocolAction.NONE,
            ServiceProtocolLogic.clientAction(
                order(serviceType = "pharmacy", protocolStage = "availability_check")
            )
        )
        assertEquals(
            ClientProtocolAction.CONFIRM_PRICE,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "pharmacy",
                    protocolStage = "availability_check",
                    confirmedPrice = 4_000L
                )
            )
        )
        assertEquals(
            ClientProtocolAction.CONFIRM_PRICE,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "pharmacy",
                    protocolStage = "substitution_offered",
                    confirmedPrice = 4_000L,
                    substituteNote = "بديل"
                )
            )
        )
        assertEquals(
            ClientProtocolAction.APPROVE_SUBSTITUTION,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "grocery",
                    protocolStage = "substitution_offered",
                    substituteNote = "بديل"
                )
            )
        )
        // بديل مطعم لا يفتح قرار بقالة.
        assertEquals(
            ClientProtocolAction.NONE,
            ServiceProtocolLogic.clientAction(
                order(
                    serviceType = "restaurant",
                    protocolStage = "substitution_offered"
                )
            )
        )
    }

    @Test
    fun legacyOrderReadsProtocolFieldsEmptyAndStageDerived() {
        val restored = FirestoreJson.orderFromFields(
            mapOf(
                "ownerId" to "u1",
                "status" to "preparing",
                "providerType" to "grocery",
                "createdAt" to 5L
            ),
            "doc-old"
        )
        assertEquals("", restored.serviceType)
        assertEquals("", restored.protocolStage)
        assertEquals("", restored.agreementType)
        assertEquals(0L, restored.agreementPrice)
        assertEquals(0L, restored.agreementStart)
        assertEquals(0L, restored.agreementEnd)
        assertEquals("", restored.pickupTime)
        assertEquals("", restored.returnTime)
        assertEquals("", restored.studentName)
        assertEquals("", restored.schoolName)
        assertEquals("", restored.prescriptionPhoto)
        assertEquals(0L, restored.confirmedPrice)
        assertEquals("", restored.substituteNote)
        assertEquals("", restored.availabilityNote)
        assertEquals("", restored.driverName)
        assertEquals(
            ProtocolStage.PREPARING,
            ServiceProtocolLogic.effectiveStage(restored)
        )
    }

    @Test
    fun protocolFieldsRoundTripThroughFirestoreFields() {
        val original = order(
            serviceType = "school_transport",
            protocolStage = "agreement_offered",
            type = ServiceType.SCHOOL_TRANSPORT,
            providerType = "school_transport"
        ).apply {
            agreementType = "monthly"
            agreementPrice = 90_000L
            agreementStart = 1_700_000_000_000L
            agreementEnd = 1_702_592_000_000L
            pickupTime = "06:30 صباحًا"
            returnTime = "02:30 ظهرًا"
            studentName = "طالب"
            schoolName = "مدرسة"
            prescriptionPhoto = ""
            confirmedPrice = 0L
            substituteNote = ""
            availabilityNote = ""
            driverName = "سائق"
        }
        val fields = FirestoreJson.orderToFields(original, "u1")
        assertEquals("school_transport", fields["serviceType"])
        assertEquals("agreement_offered", fields["protocolStage"])
        assertEquals("monthly", fields["agreementType"])
        assertEquals(90_000L, fields["agreementPrice"])
        assertEquals(1_700_000_000_000L, fields["agreementStart"])
        assertEquals(1_702_592_000_000L, fields["agreementEnd"])
        assertEquals("06:30 صباحًا", fields["pickupTime"])
        assertEquals("02:30 ظهرًا", fields["returnTime"])
        assertEquals("طالب", fields["studentName"])
        assertEquals("مدرسة", fields["schoolName"])
        assertEquals("سائق", fields["driverName"])
        val restored = FirestoreJson.orderFromFields(fields, "doc-1")
        assertEquals(original.serviceType, restored.serviceType)
        assertEquals(original.protocolStage, restored.protocolStage)
        assertEquals(original.agreementPrice, restored.agreementPrice)
        assertEquals(original.driverName, restored.driverName)
    }

    @Test
    fun newOrdersWriteInitialStagePerSection() {
        val pharmacy = FirestoreJson.orderToFields(
            order(
                serviceType = "pharmacy",
                type = ServiceType.PHARMACY,
                providerType = "pharmacy"
            ),
            "u1"
        )
        assertEquals("availability_check", pharmacy["protocolStage"])
        val school = FirestoreJson.orderToFields(
            order(
                serviceType = "school_transport",
                type = ServiceType.SCHOOL_TRANSPORT,
                providerType = "school_transport"
            ),
            "u1"
        )
        assertEquals("requested", school["protocolStage"])
        assertEquals("pending", school["status"])
    }

    @Test
    fun clientPatchesContainOnlyDecisionFields() {
        assertEquals(
            setOf("status", "protocolStage", "acceptedAt", "updatedAt"),
            FirestoreJson.protocolConfirmPatch(
                ClientProtocolAction.CONFIRM_AGREEMENT, 9L
            ).keys
        )
        assertEquals(
            "agreement_active",
            FirestoreJson.protocolConfirmPatch(
                ClientProtocolAction.CONFIRM_AGREEMENT, 9L
            )["protocolStage"]
        )
        assertEquals(
            "price_confirmed",
            FirestoreJson.protocolConfirmPatch(
                ClientProtocolAction.CONFIRM_PRICE, 9L
            )["protocolStage"]
        )
        assertEquals(
            setOf("protocolStage", "updatedAt"),
            FirestoreJson.protocolConfirmPatch(
                ClientProtocolAction.APPROVE_SUBSTITUTION, 9L
            ).keys
        )
        val reject = FirestoreJson.protocolRejectPatch(9L, "السعر مرتفع")
        assertEquals("cancelled", reject["status"])
        assertEquals("cancelled", reject["protocolStage"])
        assertEquals("السعر مرتفع", reject["cancelReason"])
        assertTrue(
            FirestoreJson.protocolConfirmPatch(ClientProtocolAction.NONE, 9L)
                .isEmpty()
        )
    }

    @Test
    fun prescriptionLimitIs300KbDecoded() {
        assertTrue(ServiceProtocolLogic.prescriptionWithinLimit(""))
        // 409600 حرف Base64 = 307200 بايت بالضبط.
        assertTrue(
            ServiceProtocolLogic.prescriptionWithinLimit("A".repeat(409_600))
        )
        assertFalse(
            ServiceProtocolLogic.prescriptionWithinLimit("A".repeat(409_604))
        )
    }

    @Test
    fun protocolTransitionsNotifyOnce() {
        val before = listOf(
            order(
                serviceType = "school_transport",
                protocolStage = "requested",
                type = ServiceType.SCHOOL_TRANSPORT
            )
        )
        val after = listOf(
            order(
                serviceType = "school_transport",
                protocolStage = "agreement_offered",
                type = ServiceType.SCHOOL_TRANSPORT
            ).apply { agreementPrice = 50_000L }
        )
        val detection = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        )
        val event = detection.events.single()
        assertEquals(OrderEventKind.PROTOCOL_CHANGED, event.kind)
        assertEquals("agreement_offered", event.protocolStage)
        assertTrue(OrderEventLogic.message(event).first.contains("اتفاق"))
        // لا تكرار عند إعادة الكشف بالبصمات المعروفة.
        assertTrue(
            OrderEventLogic.detect(
                after, after, detection.knownFingerprints
            ).events.isEmpty()
        )
    }

    @Test
    fun pharmacyPriceOfferWithoutStageChangeNotifies() {
        val before = listOf(
            order(serviceType = "pharmacy", protocolStage = "availability_check")
        )
        val after = listOf(
            order(
                serviceType = "pharmacy",
                protocolStage = "availability_check",
                confirmedPrice = 7_500L
            )
        )
        val event = OrderEventLogic.detect(
            before, after, OrderEventLogic.snapshot(before)
        ).events.single()
        assertEquals(OrderEventKind.PROTOCOL_CHANGED, event.kind)
        assertTrue(OrderEventLogic.message(event).first.contains("السعر"))
    }
}
