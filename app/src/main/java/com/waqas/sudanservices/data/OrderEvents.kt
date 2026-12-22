package com.waqas.sudanservices.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** نوع حدث طلب يستحق تنبيه العميل عند اكتشافه من التحديث الحي. */
enum class OrderEventKind {
    /** تغيرت حالة الطلب (قبول، تحضير، جاهز، استلام، في الطريق، إلغاء…). */
    STATUS_CHANGED,

    /** أُسند مندوب للطلب (أو تبدّل) ولو لم تتغير الحالة معه. */
    COURIER_ASSIGNED,

    /** سُلّم الطلب؛ حدث واحد بدل حدثي حالة وتسليم معًا. */
    DELIVERED,

    /** انتقل بروتوكول القسم: عرض اتفاق/سعر/بديل، رحلة اليوم… */
    PROTOCOL_CHANGED
}

/**
 * حدث واحد مكتشف في طلب واحد. [fingerprint] بصمة الحدث المعروفة
 * (orderId+status+courierId) فلا يُنبَّه العميل بالحدث نفسه مرتين.
 */
data class OrderEvent(
    val orderId: String,
    val kind: OrderEventKind,
    val status: OrderStatus,
    val courierId: String,
    val courierName: String,
    val orderTitle: String,
    val fingerprint: String,
    /** مرحلة البروتوكول وقت الحدث، فارغة في الطلبات القديمة. */
    val protocolStage: String = "",
    val serviceType: String = "",
    val confirmedPrice: Long = 0L,
    val agreementPrice: Long = 0L,
    val driverName: String = ""
)

/** نتيجة كشف واحد: الأحداث الجديدة وبصمات المعروف بعدها. */
data class OrderEventDetection(
    val events: List<OrderEvent>,
    val knownFingerprints: Set<String>
)

/**
 * منطق نقي لكشف أحداث الطلبات من التحديث الحي، بلا أي اعتماد
 * على أندرويد فقابل لاختبارات الوحدة: يقارن قائمة الطلبات قبل
 * الجلب وبعده، ويعيد حدثًا واحدًا لكل طلب تغيرت حالته أو أُسند
 * له مندوب أو سُلّم، ما لم تكن بصمة الحدث معروفة من قبل.
 *
 * أول تحميل ([previous] فارغة المرجع null) لا أحداث فيه إطلاقًا:
 * البيانات القديمة تُبذَر بصماتها معروفة فلا يُنبَّه العميل
 * بتاريخ طلباته عند فتح التطبيق. والطلب الذي يظهر أول مرة في
 * القائمة (من جهاز آخر مثلًا) يُبذَر كذلك بلا حدث؛ الأحداث
 * للتغيرات على طلبات كانت معروفة في القائمة السابقة.
 */
object OrderEventLogic {

    /** بصمة حدث: معرّف الطلب وحالته ومندوبه كما هي على الخادم. */
    fun fingerprint(orderId: String, status: OrderStatus, courierId: String): String =
        "$orderId|${status.serverValue}|$courierId"

    /**
     * بصمة حالة طلب كما هي الآن. بيانات البروتوكول (المرحلة
     * والسعر المؤكد وسعر الاتفاق والسائق) تدخل البصمة عند
     * وجودها فقط، فبصمة الطلب القديم تبقى كما كانت حرفيًا.
     */
    fun fingerprint(order: Order): String {
        val base = fingerprint(orderKey(order), order.effectiveStatus(), order.courierId)
        val hasProtocol = order.protocolStage.isNotBlank() ||
            order.confirmedPrice > 0L || order.agreementPrice > 0L ||
            order.driverName.isNotBlank() ||
            order.substituteNote.isNotBlank() ||
            order.availabilityNote.isNotBlank()
        if (!hasProtocol) return base
        return base + "|${order.protocolStage}|${order.confirmedPrice}" +
            "|${order.agreementPrice}|${order.driverName}" +
            "|${order.substituteNote.hashCode()}" +
            "|${order.availabilityNote.hashCode()}" +
            "|${order.agreementStart}|${order.agreementEnd}" +
            "|${order.pickupTime}"
    }

    /**
     * بصمات الحالات الحالية كلها، لبذر «المعروف» دون أحداث.
     * طلبات الخادم وحدها؛ التجريبي المحلي يتقدم مع الوقت وحده
     * فلا حدث ولا بصمة له.
     */
    fun snapshot(orders: List<Order>): Set<String> =
        orders.filter { it.serverId.isNotBlank() }.map { fingerprint(it) }.toSet()

    /**
     * يكشف أحداث الانتقال من [previous] إلى [current].
     * [knownFingerprints] بصمات أحداث/حالات سبق التعامل معها؛
     * الحدث ذو البصمة المعروفة لا يتكرر ولو عادت الحالة إليه.
     * النتيجة تحمل البصمات المعروفة بعد إضافة حالات [current]
     * كلها، فيكفي تمريرها للكشف التالي.
     */
    fun detect(
        previous: List<Order>?,
        current: List<Order>,
        knownFingerprints: Set<String>
    ): OrderEventDetection {
        val knownAfter = knownFingerprints + snapshot(current)
        if (previous == null) {
            // أول تحميل: بذر فقط، لا إشعار بالبيانات القديمة.
            return OrderEventDetection(emptyList(), knownAfter)
        }
        val previousByKey = previous.associateBy { orderKey(it) }
        val events = mutableListOf<OrderEvent>()
        for (order in current) {
            if (order.serverId.isBlank()) continue
            val before = previousByKey[orderKey(order)] ?: continue
            val statusBefore = before.effectiveStatus()
            val statusNow = order.effectiveStatus()
            val statusChanged = statusNow != statusBefore
            val courierAssigned = order.courierId.isNotBlank() &&
                order.courierId != before.courierId
            // انتقال بروتوكول القسم، أو عرض سعر صيدلية دون تغير
            // المرحلة (availability_check مع confirmedPrice جديد)،
            // أو بديل جديد، أو تعيين سائق ترحيل.
            val protocolChanged =
                order.protocolStage != before.protocolStage ||
                    order.confirmedPrice != before.confirmedPrice ||
                    order.agreementPrice != before.agreementPrice ||
                    (order.substituteNote.isNotBlank() &&
                        order.substituteNote != before.substituteNote) ||
                    (order.availabilityNote.isNotBlank() &&
                        order.availabilityNote != before.availabilityNote) ||
                    order.agreementStart != before.agreementStart ||
                    order.agreementEnd != before.agreementEnd ||
                    (order.pickupTime.isNotBlank() &&
                        order.pickupTime != before.pickupTime &&
                        before.protocolStage == "agreement_offered") ||
                    (order.driverName.isNotBlank() &&
                        order.driverName != before.driverName)
            if (!statusChanged && !courierAssigned && !protocolChanged) continue
            val fingerprint = fingerprint(order)
            if (fingerprint in knownFingerprints) continue
            val stageNow = ServiceProtocolLogic.effectiveStage(order)
            val kind = when {
                statusNow == OrderStatus.DELIVERED ||
                    stageNow == ProtocolStage.DELIVERED ||
                    stageNow == ProtocolStage.COMPLETED -> OrderEventKind.DELIVERED
                courierAssigned -> OrderEventKind.COURIER_ASSIGNED
                protocolChanged -> OrderEventKind.PROTOCOL_CHANGED
                else -> OrderEventKind.STATUS_CHANGED
            }
            events.add(
                OrderEvent(
                    orderId = orderKey(order),
                    kind = kind,
                    status = statusNow,
                    courierId = order.courierId,
                    courierName = order.courierName,
                    orderTitle = order.title,
                    fingerprint = fingerprint,
                    protocolStage = order.protocolStage,
                    serviceType = ServiceProtocolLogic.sectionOf(order).serverValue,
                    confirmedPrice = order.confirmedPrice,
                    agreementPrice = order.agreementPrice,
                    driverName = order.driverName
                )
            )
        }
        return OrderEventDetection(events, knownAfter)
    }

    /** عنوان الإشعار ونصه بالعربية كما يظهران داخل التطبيق وعلى الستار. */
    fun message(event: OrderEvent): Pair<String, String> {
        val title = event.orderTitle.ifBlank { "طلبك" }
        return when (event.kind) {
            OrderEventKind.DELIVERED ->
                "تم تسليم طلبك" to "طلبك من $title وصل إليك. بالعافية!"
            OrderEventKind.COURIER_ASSIGNED -> {
                val courier = event.courierName.ifBlank { "مندوب التوصيل" }
                "أُسند مندوب لطلبك" to
                    "المندوب $courier تولّى طلبك من $title، وحالته الآن: ${event.status.label}."
            }
            OrderEventKind.STATUS_CHANGED ->
                if (event.status == OrderStatus.CANCELLED) {
                    "أُلغي طلبك" to "طلبك من $title أُلغي. افتح التطبيق للتفاصيل."
                } else {
                    "تحديث على طلبك" to "طلبك من $title: ${event.status.label}."
                }
            OrderEventKind.PROTOCOL_CHANGED -> protocolMessage(event, title)
        }
    }

    /** عنوان ونص حدث بروتوكول بحسب مرحلته، بالعربية الواضحة. */
    private fun protocolMessage(event: OrderEvent, title: String): Pair<String, String> {
        val stage = ProtocolStage.fromServer(event.protocolStage)
        return when (stage) {
            ProtocolStage.AGREEMENT_OFFERED ->
                "وصلك عرض اتفاق ترحيل" to
                    "مقدم الترحيل $title عرض اتفاقًا" +
                    (if (event.agreementPrice > 0L) {
                        " بسعر ${Pricing.formatSdg(event.agreementPrice)}"
                    } else {
                        ""
                    }) + ". افتح الطلب لتأكيده أو رفضه."
            ProtocolStage.AGREEMENT_ACTIVE ->
                "اتفاق الترحيل سارٍ" to "اتفاقك مع $title مؤكد وساري."
            ProtocolStage.TRIP_READY ->
                "رحلة اليوم جاهزة" to "ترحيل $title جاهز لرحلة اليوم."
            ProtocolStage.TRIP_PICKED_UP ->
                "ركب الطالب" to "الطالب ركب ترحيل $title في طريقه إلى المدرسة."
            ProtocolStage.TRIP_DELIVERED ->
                "وصل الطالب إلى المدرسة" to "ترحيل $title أوصل الطالب إلى المدرسة."
            ProtocolStage.RETURNING ->
                "الترحيل في طريق العودة" to "ترحيل $title بدأ رحلة العودة."
            ProtocolStage.AVAILABILITY_CHECK ->
                if (event.confirmedPrice > 0L) {
                    "الصيدلية أكدت السعر" to
                        "صيدلية $title أكدت التوفر بسعر " +
                        "${Pricing.formatSdg(event.confirmedPrice)}. " +
                        "افتح الطلب لتأكيده قبل التحضير."
                } else {
                    "جارٍ التأكد من الدواء" to
                        "صيدلية $title تتأكد من توفر دوائك."
                }
            ProtocolStage.PRICE_CONFIRMED ->
                "تأكد سعر الدواء" to "طلبك من $title بانتظار التحضير."
            ProtocolStage.SUBSTITUTION_OFFERED ->
                "عرض بديل بانتظار موافقتك" to
                    "$title عرض بديلًا لصنف في طلبك. افتح الطلب للموافقة أو الرفض."
            ProtocolStage.SUBSTITUTION_APPROVED ->
                "وافقت على البديل" to "طلبك من $title يكمل بالبديل المتفق عليه."
            ProtocolStage.CANCELLED ->
                "أُلغي طلبك" to "طلبك من $title أُلغي. افتح التطبيق للتفاصيل."
            else ->
                "تحديث على طلبك" to
                    "طلبك من $title: ${stage?.label ?: event.status.label}."
        }
    }

    /** مفتاح مطابقة الطلب بين جلبين: معرّف الخادم، وإلا المحلي. */
    private fun orderKey(order: Order): String =
        order.serverId.ifBlank { order.id }
}
