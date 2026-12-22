package com.waqas.sudanservices.net

import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.SchoolBooking
import com.waqas.sudanservices.data.ServerSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** خطأ خادم/شبكة برسالة عربية جاهزة للعرض على العميل. */
class FirebaseException(message: String) : Exception(message)

/**
 * عميل Firebase (خدمة قوقل) عبر واجهات REST الرسمية فقط، دون أي SDK خارجي:
 * - Firebase Auth: تسجيل وإنشاء حساب بالبريد وكلمة المرور (identitytoolkit).
 * - Cloud Firestore: إنشاء وقراءة وتحديث طلبات المستخدم وحجوزاته.
 *
 * كل الدوال حاجبة (blocking) ويجب استدعاؤها من خيط خلفي.
 * لا يوجد أي مفتاح حقيقي في الكود: Project ID وWeb API Key يدخلهما
 * صاحب التطبيق من شاشة إعدادات الخادم ويُحفظان على الجهاز فقط.
 */
class FirebaseClient(private val settings: ServerSettings) {

    // ---------- المصادقة ----------

    /** إنشاء حساب جديد بالبريد وكلمة المرور. يحدّث الإعدادات بالجلسة. */
    fun signUp(email: String, password: String) {
        authRequest("signUp", email, password)
    }

    /** تسجيل الدخول بالبريد وكلمة المرور. يحدّث الإعدادات بالجلسة. */
    fun signIn(email: String, password: String) {
        authRequest("signInWithPassword", email, password)
    }

    fun signOut() {
        settings.uid = ""
        settings.idToken = ""
        settings.refreshToken = ""
        settings.tokenExpiresAt = 0L
    }

    private fun authRequest(action: String, email: String, password: String) {
        requireConfigured()
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:$action" +
            "?key=${enc(settings.apiKey)}"
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("returnSecureToken", true)
        val response = postJson(url, body, null)
        settings.email = email.trim()
        settings.uid = response.optString("localId")
        settings.idToken = response.optString("idToken")
        settings.refreshToken = response.optString("refreshToken")
        val expiresIn = response.optString("expiresIn").toLongOrNull() ?: 3600L
        settings.tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (settings.uid.isBlank() || settings.idToken.isBlank()) {
            throw FirebaseException("رد الخادم غير مكتمل، حاول مرة أخرى.")
        }
    }

    /** يجدد رمز الدخول إن انتهت صلاحيته قبل أي عملية Firestore. */
    private fun ensureFreshToken() {
        requireConfigured()
        if (settings.uid.isBlank() || settings.refreshToken.isBlank()) {
            throw FirebaseException("سجّل الدخول أولًا من شاشة حسابي لربط الطلبات بالخادم.")
        }
        if (System.currentTimeMillis() < settings.tokenExpiresAt - 60_000L) return
        val url = "https://securetoken.googleapis.com/v1/token?key=${enc(settings.apiKey)}"
        val body = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", settings.refreshToken)
        val response = postJson(url, body, null)
        settings.idToken = response.optString("id_token")
        settings.refreshToken = response.optString("refresh_token", settings.refreshToken)
        val expiresIn = response.optString("expires_in").toLongOrNull() ?: 3600L
        settings.tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (settings.idToken.isBlank()) {
            throw FirebaseException("انتهت الجلسة، سجّل الدخول من جديد.")
        }
    }

    // ---------- الطلبات ----------

    /** ينشئ طلبًا في مجموعة orders ويعيد معرّف المستند على الخادم. */
    fun createOrder(order: Order): String {
        ensureFreshToken()
        val fields = FirestoreJson.orderToFields(order, settings.uid)
        return createDocument("orders", fields)
    }

    /** يجلب طلبات المستخدم وحده من الخادم، الأحدث أولًا. */
    fun fetchOrders(): List<Order> {
        ensureFreshToken()
        return queryOwnDocuments("orders").map { (id, fields) ->
            FirestoreJson.orderFromFields(fields, id)
        }.sortedByDescending { it.createdAt }
    }

    /** يحدّث حالة طلب على الخادم (إلغاء مثلًا). */
    fun updateOrderStatus(serverId: String, status: String) {
        ensureFreshToken()
        patchDocument("orders", serverId, mapOf("status" to status))
    }

    // ---------- حجوزات ترحيل المدارس ----------

    fun createBooking(booking: SchoolBooking): String {
        ensureFreshToken()
        val fields = FirestoreJson.bookingToFields(booking, settings.uid)
        return createDocument("school_bookings", fields)
    }

    fun fetchBookings(): List<SchoolBooking> {
        ensureFreshToken()
        return queryOwnDocuments("school_bookings").map { (id, fields) ->
            FirestoreJson.bookingFromFields(fields, id)
        }.sortedByDescending { it.createdAt }
    }

    fun updateBookingCancelled(serverId: String) {
        ensureFreshToken()
        patchDocument("school_bookings", serverId, mapOf("cancelled" to true))
    }

    // ---------- Firestore REST ----------

    private fun documentsBase(): String =
        "https://firestore.googleapis.com/v1/projects/${enc(settings.projectId)}" +
            "/databases/(default)/documents"

    private fun createDocument(collection: String, fields: Map<String, Any?>): String {
        val url = "${documentsBase()}/$collection"
        val response = postJson(url, FirestoreJson.documentBody(fields), settings.idToken)
        val name = response.optString("name")
        return name.substringAfterLast('/', name)
    }

    private fun patchDocument(collection: String, documentId: String, fields: Map<String, Any?>) {
        val masks = fields.keys.joinToString("&") { "updateMask.fieldPaths=${enc(it)}" }
        val url = "${documentsBase()}/$collection/${enc(documentId)}?$masks"
        requestJson("PATCH", url, FirestoreJson.documentBody(fields), settings.idToken)
    }

    /** استعلام runQuery مقيد بـ ownerId حتى توافق قواعد الأمان. */
    private fun queryOwnDocuments(collection: String): List<Pair<String, Map<String, Any?>>> {
        val url = "${documentsBase()}:runQuery"
        val body = FirestoreJson.ownerQueryBody(collection, settings.uid)
        val raw = requestRaw("POST", url, body.toString(), settings.idToken)
        val result = mutableListOf<Pair<String, Map<String, Any?>>>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val document = entry.optJSONObject("document") ?: continue
                val name = document.optString("name")
                val id = name.substringAfterLast('/', name)
                val fieldsJson = document.optJSONObject("fields") ?: JSONObject()
                result.add(id to FirestoreJson.decodeFields(fieldsJson))
            }
        } catch (e: Exception) {
            if (e is FirebaseException) throw e
            throw FirebaseException("تعذر قراءة رد الخادم، حاول لاحقًا.")
        }
        return result
    }

    // ---------- HTTP ----------

    private fun requireConfigured() {
        if (!settings.isConfigured) {
            throw FirebaseException(
                "الخادم غير مضبوط بعد. أدخل Project ID وWeb API Key من شاشة حسابي."
            )
        }
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun postJson(url: String, body: JSONObject, bearer: String?): JSONObject {
        val raw = requestRaw("POST", url, body.toString(), bearer)
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw FirebaseException("رد غير متوقع من الخادم، حاول لاحقًا.")
        }
    }

    private fun requestJson(method: String, url: String, body: JSONObject, bearer: String?): JSONObject {
        val raw = requestRaw(method, url, body.toString(), bearer)
        if (raw.isBlank()) return JSONObject()
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun requestRaw(method: String, url: String, body: String, bearer: String?): String {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                if (!bearer.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearer")
                }
            }
            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(body)
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = if (stream == null) "" else BufferedReader(
                InputStreamReader(stream, StandardCharsets.UTF_8)
            ).use { it.readText() }
            if (code !in 200..299) {
                throw FirebaseException(arabicError(code, text))
            }
            return text
        } catch (e: FirebaseException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw FirebaseException("لا يوجد اتصال بالإنترنت، تحقق من الشبكة وحاول مجددًا.")
        } catch (e: java.net.SocketTimeoutException) {
            throw FirebaseException("الشبكة بطيئة وانتهت مهلة الاتصال بالخادم، حاول مجددًا.")
        } catch (e: Exception) {
            throw FirebaseException("تعذر الاتصال بخادم قوقل الآن، حاول بعد قليل.")
        } finally {
            connection?.disconnect()
        }
    }

    /** يحوّل أخطاء Firebase إلى عبارات عربية واضحة للعميل. */
    private fun arabicError(code: Int, body: String): String {
        val serverMessage = try {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message") ?: ""
        } catch (e: Exception) {
            ""
        }
        return when {
            serverMessage.contains("EMAIL_EXISTS") ->
                "هذا البريد مسجل من قبل، سجّل الدخول بدل إنشاء حساب."
            serverMessage.contains("EMAIL_NOT_FOUND") ||
                serverMessage.contains("INVALID_LOGIN_CREDENTIALS") ->
                "البريد أو كلمة المرور غير صحيحة."
            serverMessage.contains("INVALID_PASSWORD") ->
                "كلمة المرور غير صحيحة."
            serverMessage.contains("WEAK_PASSWORD") ->
                "كلمة المرور ضعيفة، اختر 6 أحرف على الأقل."
            serverMessage.contains("INVALID_EMAIL") ->
                "صيغة البريد الإلكتروني غير صحيحة."
            serverMessage.contains("USER_DISABLED") ->
                "هذا الحساب موقوف، راجع إدارة التطبيق."
            serverMessage.contains("TOO_MANY_ATTEMPTS") ->
                "محاولات كثيرة متتالية، انتظر قليلًا ثم حاول."
            serverMessage.contains("API key not valid") || serverMessage.contains("API_KEY_INVALID") ->
                "Web API Key غير صحيح، راجعه في إعدادات الخادم."
            code == 401 || code == 403 ->
                "رفض الخادم الطلب: تأكد من تسجيل الدخول ومن قواعد أمان Firestore."
            code == 404 ->
                "لم يُعثر على المشروع أو قاعدة البيانات، راجع Project ID وإنشاء Firestore."
            code >= 500 ->
                "خادم قوقل مشغول الآن، حاول بعد دقائق."
            else -> "حدث خطأ في الخادم (رمز $code)، حاول مجددًا."
        }
    }
}
