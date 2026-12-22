package com.waqas.sudanservices.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * الحفظ المحلي على الجهاز: الملف الشخصي، جلسة الحساب، الطلبات
 * وحجوزات الترحيل كذاكرة مؤقتة. إعدادات الخادم لا تُحفظ هنا
 * إطلاقًا؛ هي خاصة ومدمجة داخليًا في التطبيق.
 */
class LocalStore(context: Context) {

    private val prefs = context.getSharedPreferences("sudan_services", Context.MODE_PRIVATE)

    // ---------- الملف الشخصي ----------

    fun loadProfile(): Profile = Profile(
        name = prefs.getString("profile_name", "") ?: "",
        phone = prefs.getString("profile_phone", "") ?: "",
        area = prefs.getString("profile_area", "") ?: "",
        address = prefs.getString("profile_address", "") ?: ""
    )

    fun saveProfile(profile: Profile) {
        prefs.edit()
            .putString("profile_name", profile.name)
            .putString("profile_phone", profile.phone)
            .putString("profile_area", profile.area)
            .putString("profile_address", profile.address)
            .apply()
    }

    // ---------- جلسة الحساب ----------

    fun loadSettings(): ServerSettings = ServerSettings(
        email = prefs.getString("fb_email", "") ?: "",
        uid = prefs.getString("fb_uid", "") ?: "",
        idToken = prefs.getString("fb_id_token", "") ?: "",
        refreshToken = prefs.getString("fb_refresh_token", "") ?: "",
        tokenExpiresAt = prefs.getLong("fb_token_expires", 0L),
        memberStatus = MemberStatus.fromServer(prefs.getString("member_status", null))
    )

    fun saveSettings(settings: ServerSettings) {
        prefs.edit()
            // إزالة أي تجاوز قديم لإعدادات الخادم من نسخ سابقة نهائيًا.
            .remove("fb_project")
            .remove("fb_api_key")
            .putString("fb_email", settings.email)
            .putString("fb_uid", settings.uid)
            .putString("fb_id_token", settings.idToken)
            .putString("fb_refresh_token", settings.refreshToken)
            .putLong("fb_token_expires", settings.tokenExpiresAt)
            .putString("member_status", settings.memberStatus.serverValue)
            .apply()
    }

    /**
     * هل سبق تسجيل مستند هذا العضو؟ يميّز أول دخول (يُنشأ المستند)
     * عن حذف الأدمن للمستند (لا يُعاد إنشاؤه من تطبيق العميل).
     */
    fun wasMemberRegistered(uid: String): Boolean =
        uid.isNotBlank() && prefs.getString("member_registered_uid", "") == uid

    fun markMemberRegistered(uid: String) {
        if (uid.isNotBlank()) {
            prefs.edit().putString("member_registered_uid", uid).apply()
        }
    }

    // ---------- الطلبات ----------

    fun loadOrders(): MutableList<Order> {
        val raw = prefs.getString("orders", "[]") ?: "[]"
        val result = mutableListOf<Order>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                orderFromJson(array.getJSONObject(i))?.let { result.add(it) }
            }
        } catch (e: Exception) {
            // بيانات تالفة: نبدأ من قائمة فارغة بدل الانهيار.
        }
        return result.sortedByDescending { it.createdAt }.toMutableList()
    }

    fun saveOrders(orders: List<Order>) {
        val array = JSONArray()
        orders.take(MAX_KEPT).forEach { array.put(orderToJson(it)) }
        prefs.edit().putString("orders", array.toString()).apply()
    }

    // ---------- حجوزات الترحيل ----------

    fun loadBookings(): MutableList<SchoolBooking> {
        val raw = prefs.getString("bookings", "[]") ?: "[]"
        val result = mutableListOf<SchoolBooking>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                bookingFromJson(array.getJSONObject(i))?.let { result.add(it) }
            }
        } catch (e: Exception) {
            // كما في الطلبات: لا انهيار بسبب بيانات تالفة.
        }
        return result.sortedByDescending { it.createdAt }.toMutableList()
    }

    fun saveBookings(bookings: List<SchoolBooking>) {
        val array = JSONArray()
        bookings.take(MAX_KEPT).forEach { array.put(bookingToJson(it)) }
        prefs.edit().putString("bookings", array.toString()).apply()
    }

    companion object {
        private const val MAX_KEPT = 100

        fun orderToJson(order: Order): JSONObject {
            val lines = JSONArray()
            order.lines.forEach { line ->
                lines.put(
                    JSONObject()
                        .put("name", line.name)
                        .put("quantity", line.quantity)
                        .put("unitPrice", line.unitPrice)
                )
            }
            return JSONObject()
                .put("id", order.id)
                .put("type", order.type.name)
                .put("title", order.title)
                .put("lines", lines)
                .put("subtotal", order.subtotal)
                .put("deliveryFee", order.deliveryFee)
                .put("total", order.total)
                .put("address", order.address)
                .put("phone", order.phone)
                .put("notes", order.notes)
                .put("createdAt", order.createdAt)
                .put("status", order.status.name)
                .put("serverId", order.serverId)
        }

        fun orderFromJson(json: JSONObject): Order? {
            return try {
                val linesArray = json.optJSONArray("lines") ?: JSONArray()
                val lines = mutableListOf<OrderLine>()
                for (i in 0 until linesArray.length()) {
                    val l = linesArray.getJSONObject(i)
                    lines.add(
                        OrderLine(
                            name = l.optString("name"),
                            quantity = l.optInt("quantity", 1),
                            unitPrice = l.optLong("unitPrice", 0L)
                        )
                    )
                }
                Order(
                    id = json.optString("id"),
                    type = ServiceType.values().firstOrNull { it.name == json.optString("type") }
                        ?: ServiceType.GROCERY,
                    title = json.optString("title"),
                    lines = lines,
                    subtotal = json.optLong("subtotal"),
                    deliveryFee = json.optLong("deliveryFee"),
                    total = json.optLong("total"),
                    address = json.optString("address"),
                    phone = json.optString("phone"),
                    notes = json.optString("notes"),
                    createdAt = json.optLong("createdAt"),
                    status = OrderStatus.fromName(json.optString("status")),
                    serverId = json.optString("serverId")
                )
            } catch (e: Exception) {
                null
            }
        }

        fun bookingToJson(booking: SchoolBooking): JSONObject = JSONObject()
            .put("id", booking.id)
            .put("studentName", booking.studentName)
            .put("school", booking.school)
            .put("area", booking.area)
            .put("pickupPoint", booking.pickupPoint)
            .put("plan", booking.plan.name)
            .put("direction", booking.direction.name)
            .put("daysPerWeek", booking.daysPerWeek)
            .put("price", booking.price)
            .put("phone", booking.phone)
            .put("notes", booking.notes)
            .put("createdAt", booking.createdAt)
            .put("confirmed", booking.confirmed)
            .put("cancelled", booking.cancelled)
            .put("serverId", booking.serverId)

        fun bookingFromJson(json: JSONObject): SchoolBooking? {
            return try {
                SchoolBooking(
                    id = json.optString("id"),
                    studentName = json.optString("studentName"),
                    school = json.optString("school"),
                    area = json.optString("area"),
                    pickupPoint = json.optString("pickupPoint"),
                    plan = SchoolPlan.values().firstOrNull { it.name == json.optString("plan") }
                        ?: SchoolPlan.MONTHLY,
                    direction = TripDirection.values()
                        .firstOrNull { it.name == json.optString("direction") }
                        ?: TripDirection.BOTH,
                    daysPerWeek = json.optInt("daysPerWeek", 5),
                    price = json.optLong("price"),
                    phone = json.optString("phone"),
                    notes = json.optString("notes"),
                    createdAt = json.optLong("createdAt"),
                    confirmed = json.optBoolean("confirmed"),
                    cancelled = json.optBoolean("cancelled"),
                    serverId = json.optString("serverId")
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
