package com.waqas.sudanservices.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** نوع الخدمة المطلوبة. */
enum class ServiceType(val label: String) {
    GROCERY("مقاضي وبقالة"),
    RESTAURANT("طلب مطعم"),
    PARCEL("توصيل طرد"),
    PHARMACY("صيدلية"),
    HOME_SERVICE("صيانة منزلية"),
    CLEANING("تنظيف")
}

/** حالة الطلب كما تظهر للعميل. */
enum class OrderStatus(val label: String) {
    REVIEW("قيد المراجعة"),
    PREPARING("قيد التحضير"),
    ON_WAY("في الطريق"),
    DELIVERED("تم التوصيل"),
    CANCELLED("ملغي");

    companion object {
        fun fromName(name: String?): OrderStatus =
            values().firstOrNull { it.name == name } ?: REVIEW
    }
}

data class Product(
    val id: String,
    val name: String,
    val unit: String,
    val price: Long,
    val category: String,
    val description: String = ""
)

data class Store(
    val id: String,
    val name: String,
    val type: ServiceType,
    val area: String,
    val rating: Double,
    val deliveryMinutes: Int,
    val deliveryFee: Long,
    val minOrder: Long,
    val tagline: String,
    val products: List<Product>
)

data class CartItem(val product: Product, var quantity: Int) {
    val lineTotal: Long get() = product.price * quantity
}

/** سطر ملخص داخل الطلب بعد إتمامه. */
data class OrderLine(val name: String, val quantity: Int, val unitPrice: Long) {
    val lineTotal: Long get() = unitPrice * quantity
}

data class Order(
    val id: String,
    val type: ServiceType,
    val title: String,
    val lines: List<OrderLine>,
    val subtotal: Long,
    val deliveryFee: Long,
    val total: Long,
    val address: String,
    val phone: String,
    val notes: String,
    val createdAt: Long,
    var status: OrderStatus = OrderStatus.REVIEW,
    var serverId: String = ""
) {
    /**
     * الحالة الفعلية المعروضة. في الوضع التجريبي تتقدم الحالة مع مرور
     * الوقت حتى يرى العميل دورة الطلب كاملة؛ الإلغاء والتوصيل نهائيان.
     */
    fun effectiveStatus(now: Long = System.currentTimeMillis()): OrderStatus {
        if (status == OrderStatus.CANCELLED || status == OrderStatus.DELIVERED) return status
        val elapsedMinutes = (now - createdAt) / 60_000L
        val byTime = when {
            elapsedMinutes < 2 -> OrderStatus.REVIEW
            elapsedMinutes < 10 -> OrderStatus.PREPARING
            elapsedMinutes < 25 -> OrderStatus.ON_WAY
            else -> OrderStatus.DELIVERED
        }
        return if (byTime.ordinal > status.ordinal) byTime else status
    }

    fun canCancel(now: Long = System.currentTimeMillis()): Boolean =
        effectiveStatus(now) == OrderStatus.REVIEW
}

enum class SchoolPlan(val label: String) {
    WEEKLY("أسبوعي"),
    MONTHLY("شهري")
}

enum class TripDirection(val label: String) {
    TO_SCHOOL("ذهاب فقط"),
    FROM_SCHOOL("عودة فقط"),
    BOTH("ذهاب وعودة")
}

data class SchoolBooking(
    val id: String,
    val studentName: String,
    val school: String,
    val area: String,
    val pickupPoint: String,
    val plan: SchoolPlan,
    val direction: TripDirection,
    val daysPerWeek: Int,
    val price: Long,
    val phone: String,
    val notes: String,
    val createdAt: Long,
    var confirmed: Boolean = false,
    var cancelled: Boolean = false,
    var serverId: String = ""
) {
    fun statusLabel(now: Long = System.currentTimeMillis()): String = when {
        cancelled -> "ملغي"
        confirmed || now - createdAt > 3 * 60_000L -> "مؤكد"
        else -> "قيد المراجعة"
    }
}

data class Profile(
    var name: String = "",
    var phone: String = "",
    var area: String = "",
    var address: String = ""
)

/**
 * جلسة حساب العميل فقط. إعدادات الخادم خاصة ومدمجة داخليًا في
 * التطبيق (FirebaseConfig) ولا تُحفظ هنا ولا تُعدَّل من الواجهة.
 */
data class ServerSettings(
    var email: String = "",
    var uid: String = "",
    var idToken: String = "",
    var refreshToken: String = "",
    var tokenExpiresAt: Long = 0L,
    /** آخر حالة عضو معروفة، لتطبيق التجميد فور فتح التطبيق. */
    var memberStatus: MemberStatus = MemberStatus.UNKNOWN
) {
    val isSignedIn: Boolean get() = uid.isNotBlank() && idToken.isNotBlank()
}
