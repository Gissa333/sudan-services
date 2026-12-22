package com.waqas.sudanservices.net

import com.waqas.sudanservices.data.Member
import com.waqas.sudanservices.data.MemberStatus
import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.OrderLine
import com.waqas.sudanservices.data.OrderStatus
import com.waqas.sudanservices.data.SchoolBooking
import com.waqas.sudanservices.data.SchoolPlan
import com.waqas.sudanservices.data.ServiceType
import com.waqas.sudanservices.data.TripDirection
import org.json.JSONArray
import org.json.JSONObject

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * ترميز وفك ترميز مستندات Cloud Firestore بصيغة REST الرسمية:
 * كل قيمة تُغلّف بنوعها مثل {"stringValue": "..."} و{"integerValue": "5"}.
 * منطق نقي قابل للاختبار دون شبكة.
 */
object FirestoreJson {

    /** يحوّل قيمة Kotlin إلى قيمة Firestore مغلفة بالنوع. */
    fun encodeValue(value: Any?): JSONObject = when (value) {
        null -> JSONObject().put("nullValue", JSONObject.NULL)
        is String -> JSONObject().put("stringValue", value)
        is Boolean -> JSONObject().put("booleanValue", value)
        is Int -> JSONObject().put("integerValue", value.toString())
        is Long -> JSONObject().put("integerValue", value.toString())
        is Double -> JSONObject().put("doubleValue", value)
        is Float -> JSONObject().put("doubleValue", value.toDouble())
        is List<*> -> {
            val array = JSONArray()
            value.forEach { array.put(encodeValue(it)) }
            JSONObject().put("arrayValue", JSONObject().put("values", array))
        }
        is Map<*, *> -> {
            val fields = JSONObject()
            value.forEach { (k, v) -> fields.put(k.toString(), encodeValue(v)) }
            JSONObject().put("mapValue", JSONObject().put("fields", fields))
        }
        else -> JSONObject().put("stringValue", value.toString())
    }

    /** يفك قيمة Firestore مغلفة بالنوع إلى قيمة Kotlin. */
    fun decodeValue(json: JSONObject): Any? = when {
        json.has("stringValue") -> json.optString("stringValue")
        json.has("booleanValue") -> json.optBoolean("booleanValue")
        json.has("integerValue") -> json.optString("integerValue").toLongOrNull() ?: 0L
        json.has("doubleValue") -> json.optDouble("doubleValue", 0.0)
        json.has("timestampValue") -> json.optString("timestampValue")
        json.has("arrayValue") -> {
            val values = json.optJSONObject("arrayValue")?.optJSONArray("values") ?: JSONArray()
            val list = mutableListOf<Any?>()
            for (i in 0 until values.length()) {
                list.add(decodeValue(values.getJSONObject(i)))
            }
            list
        }
        json.has("mapValue") -> {
            val fields = json.optJSONObject("mapValue")?.optJSONObject("fields") ?: JSONObject()
            decodeFields(fields)
        }
        else -> null
    }

    /** يرمّز خريطة حقول كاملة إلى كائن fields الخاص بـ Firestore. */
    fun encodeFields(fields: Map<String, Any?>): JSONObject {
        val result = JSONObject()
        fields.forEach { (k, v) -> result.put(k, encodeValue(v)) }
        return result
    }

    /** يفك كائن fields إلى خريطة قيم Kotlin. */
    fun decodeFields(fields: JSONObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        val keys = fields.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = decodeValue(fields.getJSONObject(key))
        }
        return result
    }

    /** جسم طلب إنشاء مستند: {"fields": {...}} */
    fun documentBody(fields: Map<String, Any?>): JSONObject =
        JSONObject().put("fields", encodeFields(fields))

    // ---------- الطلبات ----------

    fun orderToFields(order: Order, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "localId" to order.id,
        "type" to order.type.name,
        "title" to order.title,
        "lines" to order.lines.map {
            mapOf("name" to it.name, "quantity" to it.quantity, "unitPrice" to it.unitPrice)
        },
        "subtotal" to order.subtotal,
        "deliveryFee" to order.deliveryFee,
        "total" to order.total,
        "address" to order.address,
        "phone" to order.phone,
        "notes" to order.notes,
        "createdAt" to order.createdAt,
        "status" to order.status.name
    )

    fun orderFromFields(fields: Map<String, Any?>, serverId: String): Order {
        val rawLines = fields["lines"] as? List<*> ?: emptyList<Any?>()
        val lines = rawLines.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            OrderLine(
                name = map["name"]?.toString() ?: "",
                quantity = (map["quantity"] as? Number)?.toInt() ?: 1,
                unitPrice = (map["unitPrice"] as? Number)?.toLong() ?: 0L
            )
        }
        return Order(
            id = fields["localId"]?.toString()?.ifBlank { serverId } ?: serverId,
            type = ServiceType.values().firstOrNull { it.name == fields["type"]?.toString() }
                ?: ServiceType.GROCERY,
            title = fields["title"]?.toString() ?: "",
            lines = lines,
            subtotal = (fields["subtotal"] as? Number)?.toLong() ?: 0L,
            deliveryFee = (fields["deliveryFee"] as? Number)?.toLong() ?: 0L,
            total = (fields["total"] as? Number)?.toLong() ?: 0L,
            address = fields["address"]?.toString() ?: "",
            phone = fields["phone"]?.toString() ?: "",
            notes = fields["notes"]?.toString() ?: "",
            createdAt = (fields["createdAt"] as? Number)?.toLong() ?: 0L,
            status = OrderStatus.fromName(fields["status"]?.toString()),
            serverId = serverId
        )
    }

    // ---------- حجوزات ترحيل المدارس ----------

    fun bookingToFields(booking: SchoolBooking, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "localId" to booking.id,
        "studentName" to booking.studentName,
        "school" to booking.school,
        "area" to booking.area,
        "pickupPoint" to booking.pickupPoint,
        "plan" to booking.plan.name,
        "direction" to booking.direction.name,
        "daysPerWeek" to booking.daysPerWeek,
        "price" to booking.price,
        "phone" to booking.phone,
        "notes" to booking.notes,
        "createdAt" to booking.createdAt,
        "confirmed" to booking.confirmed,
        "cancelled" to booking.cancelled
    )

    fun bookingFromFields(fields: Map<String, Any?>, serverId: String): SchoolBooking =
        SchoolBooking(
            id = fields["localId"]?.toString()?.ifBlank { serverId } ?: serverId,
            studentName = fields["studentName"]?.toString() ?: "",
            school = fields["school"]?.toString() ?: "",
            area = fields["area"]?.toString() ?: "",
            pickupPoint = fields["pickupPoint"]?.toString() ?: "",
            plan = SchoolPlan.values().firstOrNull { it.name == fields["plan"]?.toString() }
                ?: SchoolPlan.MONTHLY,
            direction = TripDirection.values()
                .firstOrNull { it.name == fields["direction"]?.toString() }
                ?: TripDirection.BOTH,
            daysPerWeek = (fields["daysPerWeek"] as? Number)?.toInt() ?: 5,
            price = (fields["price"] as? Number)?.toLong() ?: 0L,
            phone = fields["phone"]?.toString() ?: "",
            notes = fields["notes"]?.toString() ?: "",
            createdAt = (fields["createdAt"] as? Number)?.toLong() ?: 0L,
            confirmed = fields["confirmed"] as? Boolean ?: false,
            cancelled = fields["cancelled"] as? Boolean ?: false,
            serverId = serverId
        )


    // ---------- مستند العضو users/{uid} ----------

    /**
     * حقول إنشاء مستند العضو عند أول دخول. الحالة والدور ثابتان
     * هنا (active/member) ولا يملك العميل تغييرهما بعد ذلك.
     */
    fun memberToFields(member: Member): Map<String, Any?> = linkedMapOf(
        "email" to member.email,
        "name" to member.name,
        "phone" to member.phone,
        "district" to member.district,
        "status" to MemberStatus.ACTIVE.serverValue,
        "role" to Member.ROLE_MEMBER,
        "createdAt" to member.createdAt,
        "lastLoginAt" to member.lastLoginAt
    )

    fun memberFromFields(fields: Map<String, Any?>, uid: String): Member = Member(
        uid = uid,
        email = fields["email"]?.toString() ?: "",
        name = fields["name"]?.toString() ?: "",
        phone = fields["phone"]?.toString() ?: "",
        district = fields["district"]?.toString() ?: "",
        status = MemberStatus.fromServer(fields["status"]?.toString()),
        role = fields["role"]?.toString()?.ifBlank { Member.ROLE_MEMBER }
            ?: Member.ROLE_MEMBER,
        createdAt = (fields["createdAt"] as? Number)?.toLong() ?: 0L,
        lastLoginAt = (fields["lastLoginAt"] as? Number)?.toLong() ?: 0L
    )

    /**
     * الحقول الوحيدة التي يحدّثها العميل في مستنده: بياناته ووقت
     * آخر دخول. لا status ولا role ولا email إطلاقًا.
     * القيم الفارغة لا تمسح بيانات محفوظة من قبل.
     */
    fun memberProfilePatch(
        name: String,
        phone: String,
        district: String,
        lastLoginAt: Long
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>()
        if (name.isNotBlank()) patch["name"] = name
        if (phone.isNotBlank()) patch["phone"] = phone
        if (district.isNotBlank()) patch["district"] = district
        patch["lastLoginAt"] = lastLoginAt
        return patch
    }

    /** جسم استعلام runQuery لجلب مستندات المستخدم وحده من مجموعة. */
    fun ownerQueryBody(collection: String, ownerId: String): JSONObject {
        val where = JSONObject().put(
            "fieldFilter",
            JSONObject()
                .put("field", JSONObject().put("fieldPath", "ownerId"))
                .put("op", "EQUAL")
                .put("value", JSONObject().put("stringValue", ownerId))
        )
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("where", where)
            .put("limit", 100)
        return JSONObject().put("structuredQuery", structured)
    }
}
