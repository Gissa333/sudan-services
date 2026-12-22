package com.waqas.sudanservices.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** نوع حدث طلب يستحق تنبيه العميل عند اكتشافه من التحديث الحي. */
enum class OrderEventKind {
    /** تغيرت حالة الطلب (قبول، تحضير، جاهز، استلام، في الطريق، إلغاء…). */
    STATUS_CHANGED,

    /** أُسند مندوب للطلب (أو تبدّل) ولو لم تتغير الحالة معه. */
    COURIER_ASSIGNED,

    /** سُلّم الطلب؛ حدث واحد بدل حدثي حالة وتسليم معًا. */
    DELIVERED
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
    val fingerprint: String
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

    /** بصمة حالة طلب كما هي الآن. */
    fun fingerprint(order: Order): String =
        fingerprint(orderKey(order), order.effectiveStatus(), order.courierId)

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
            if (!statusChanged && !courierAssigned) continue
            val fingerprint = fingerprint(order)
            if (fingerprint in knownFingerprints) continue
            val kind = when {
                statusNow == OrderStatus.DELIVERED -> OrderEventKind.DELIVERED
                courierAssigned -> OrderEventKind.COURIER_ASSIGNED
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
                    fingerprint = fingerprint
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
        }
    }

    /** مفتاح مطابقة الطلب بين جلبين: معرّف الخادم، وإلا المحلي. */
    private fun orderKey(order: Order): String =
        order.serverId.ifBlank { order.id }
}
