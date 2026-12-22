package com.waqas.sudanservices

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.graphics.Typeface
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.waqas.sudanservices.data.AgreementType
import com.waqas.sudanservices.data.Cart
import com.waqas.sudanservices.data.ClientProtocolAction
import com.waqas.sudanservices.data.CatalogRefreshLogic
import com.waqas.sudanservices.data.Catalog
import com.waqas.sudanservices.data.GeoPoint
import com.waqas.sudanservices.data.LocalStore
import com.waqas.sudanservices.data.MemberLogic
import com.waqas.sudanservices.data.MemberStatus
import com.waqas.sudanservices.data.Order
import com.waqas.sudanservices.data.OrderLine
import com.waqas.sudanservices.data.OrderEvent
import com.waqas.sudanservices.data.OrderEventLogic
import com.waqas.sudanservices.data.OrderLogic
import com.waqas.sudanservices.data.OrderStatus
import com.waqas.sudanservices.data.Pricing
import com.waqas.sudanservices.data.ProtocolServiceType
import com.waqas.sudanservices.data.ProtocolStage
import com.waqas.sudanservices.data.Profile
import com.waqas.sudanservices.data.Provider
import com.waqas.sudanservices.data.ProviderProduct
import com.waqas.sudanservices.data.ProviderType
import com.waqas.sudanservices.data.SchoolBooking
import com.waqas.sudanservices.data.SchoolPlan
import com.waqas.sudanservices.data.ServerSettings
import com.waqas.sudanservices.data.ServiceProtocolLogic
import com.waqas.sudanservices.data.ServiceType
import com.waqas.sudanservices.data.Store
import com.waqas.sudanservices.data.TripDirection
import com.waqas.sudanservices.net.FirebaseClient
import com.waqas.sudanservices.net.FirebaseException
import com.waqas.sudanservices.ui.Design
import com.waqas.sudanservices.ui.DrawnMapView
import com.waqas.sudanservices.ui.IconDrawable
import com.waqas.sudanservices.ui.IconType
import com.waqas.sudanservices.ui.MapMarker
import com.waqas.sudanservices.ui.MapMarkerKind
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.
// المالك: وقاص عباس جاويش التوم — wjaweesh@gmail.com — +966545237041

/**
 * «خدماتنا» — تطبيق خدمات سوداني: توصيل مقاضي وطلبات بقالات ومطاعم،
 * ترحيل مدارس، طرود، صيدلية، وخدمات منزلية. الخادم خاص ومدمج
 * داخليًا ولا يظهر للعميل ولا يُعدَّل من الواجهة.
 */
class MainActivity : Activity() {

    private enum class Tab { HOME, ORDERS, SCHOOL, ACCOUNT }

    private lateinit var local: LocalStore
    private lateinit var profile: Profile
    private lateinit var settings: ServerSettings
    private val cart = Cart()
    private var orders: MutableList<Order> = mutableListOf()
    private var bookings: MutableList<SchoolBooking> = mutableListOf()
    /** مقدمو خدمة حقيقيون وأصنافهم من الخادم؛ الكتالوج عام للقراءة. */
    private var providers: List<Provider> = emptyList()
    private var providerProducts: List<ProviderProduct> = emptyList()
    private var providersLoading: Boolean = false
    private var providersLastSuccessAt: Long = 0L
    /** بصمة آخر كتالوج معروض؛ لا إعادة رسم إن لم تتغير فعليًا. */
    private var catalogFingerprint: Int? = null
    /** جلب «طلباتي» جارٍ الآن فلا يتكرر متزامنًا مع نبضة أو زر. */
    private var ordersLoading: Boolean = false
    /** نوع الشاشة الحالية لتحديثها عند وصول المقدمين دون إرباك العميل. */
    private var screenKind: String = "home"
    /** معرّف الطلب المفتوح في شاشة التتبع، لبصمة إعادة رسمها. */
    private var detailOrderId: String? = null
    /** نبضة الإبقاء حيًا أثناء الواجهة فقط؛ تُزال في onPause/onDestroy. */
    private var keepAliveRunnable: Runnable? = null
    /** عمل نبضة جارٍ الآن فلا تبدأ نبضة أخرى متزامنة معه. */
    private var keepAliveInFlight: Boolean = false
    /** إشعارات الطلبات الاختيارية كما اختارها العميل في حسابي. */
    private var notificationsEnabled: Boolean = false
    /**
     * هل بُذرت حالات الطلبات من أول جلب خادم في هذه الجلسة؟
     * قبلها لا أحداث ولا إشعارات بالبيانات القديمة.
     */
    private var orderEventsBaselined: Boolean = false
    /** بصمات أحداث/حالات طلبات معروفة فلا يتكرر إشعارها. */
    private var knownOrderEventFingerprints: Set<String> = emptySet()
    /** بطاقة التنبيه العلوية داخل التطبيق وطابورها المؤقت. */
    private lateinit var bannerHost: FrameLayout
    private val bannerQueue = mutableListOf<Pair<String, String>>()
    private var bannerShowing: Boolean = false
    private var bannerDismissRunnable: Runnable? = null
    /** مصفاة قسم «طلباتي» الحالية؛ null تعني كل الأقسام مجمعة. */
    private var ordersSectionFilter: ProtocolServiceType? = null
    /** رد صورة روشتة ملتقطة بالكاميرا لنموذج الصيدلية المفتوح. */
    private var pendingPrescriptionCapture: ((String) -> Unit)? = null
    /** رد ملء موقع العميل بعد منح إذن الموقع. */
    private var pendingLocationFill: ((GeoPoint?) -> Unit)? = null
    private var locationListener: LocationListener? = null

    private lateinit var content: FrameLayout
    private val navItems = mutableMapOf<Tab, LinearLayout>()
    private var currentTab: Tab = Tab.HOME
    private val stack = mutableListOf<() -> View>()
    /** حالة العضو كما حددتها الإدارة؛ التجميد يمنع الطلبات والحجوزات. */
    private var memberStatus: MemberStatus = MemberStatus.UNKNOWN
    private var memberDeleted: Boolean = false
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        local = LocalStore(this)
        notificationsEnabled = local.loadNotificationsEnabled()
        profile = local.loadProfile()
        settings = local.loadSettings()
        memberStatus = settings.memberStatus
        orders = local.loadOrders()
        bookings = local.loadBookings()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.BG)
        }
        content = FrameLayout(this)
        column.addView(
            content,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        column.addView(bottomNav())
        // طبقة علوية لبطاقة تنبيه خفيفة لا تعيق استعمال الشاشة.
        val root = FrameLayout(this)
        root.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        bannerHost = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(
            bannerHost,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )
        setContentView(root)
        if (intent?.getBooleanExtra(EXTRA_OPEN_ORDERS, false) == true) {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
        } else {
            replaceRoot(Tab.HOME) { homeScreen() }
        }
        // الكتالوج عام: يُقرأ دائمًا عند البدء دون تسجيل دخول،
        // وفحص حالة العضو إن وجدت جلسة.
        loadProviders()
        if (settings.isSignedIn) {
            checkMemberStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        // العودة للتطبيق تحدّث الكتالوج فورًا حتى تظهر أصناف
        // أُضيفت أثناء غياب العميل.
        loadProviders(force = true)
        // نبضة الإبقاء حيًا كل 3 ثوانٍ ما دامت الواجهة ظاهرة فقط؛
        // تحدّث الكتالوج وطلباتي وشاشة التتبع المفتوحة معًا.
        startKeepAlive()
    }

    override fun onPause() {
        super.onPause()
        stopKeepAlive()
        stopLocationUpdates()
    }

    override fun onDestroy() {
        stopKeepAlive()
        stopLocationUpdates()
        // لا ردّ مؤجل يمسك النشاط بعد تدميره (تسرب Handler).
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    /** ضغط إشعار طلب والتطبيق مفتوح: يفتح «طلباتي» مباشرة. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_ORDERS, false)) {
            replaceRoot(Tab.ORDERS) { ordersScreen() }
        }
    }

    /** نتيجة كاميرا الروشتة: صورة مصغرة من تطبيق الكاميرا نفسه. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PRESCRIPTION_CAMERA_REQUEST_CODE) return
        val callback = pendingPrescriptionCapture
        pendingPrescriptionCapture = null
        if (resultCode != RESULT_OK) {
            callback?.invoke("")
            return
        }
        @Suppress("DEPRECATION")
        val bitmap = data?.extras?.get("data") as? Bitmap
        val encoded = bitmap?.let { compressPrescriptionPhoto(it) } ?: ""
        if (encoded.isBlank()) {
            toast("تعذر التقاط صورة الروشتة، جرّب مرة أخرى.")
        }
        callback?.invoke(encoded)
    }

    /**
     * يفتح كاميرا الجهاز لتصوير الروشتة دون إذن كاميرا خاص
     * (تفويض لتطبيق الكاميرا يعمل على minSdk 24)، ويعيد Base64
     * مضغوطة أو فارغة عند الإلغاء/التعذر.
     */
    private fun capturePrescriptionPhoto(callback: (String) -> Unit) {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        if (intent.resolveActivity(packageManager) == null) {
            toast("لا يوجد تطبيق كاميرا على هذا الجهاز.")
            callback("")
            return
        }
        pendingPrescriptionCapture = callback
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, PRESCRIPTION_CAMERA_REQUEST_CODE)
        } catch (e: Exception) {
            pendingPrescriptionCapture = null
            toast("تعذر فتح الكاميرا، جرّب مرة أخرى.")
            callback("")
        }
    }

    /**
     * يضغط صورة الروشتة JPEG ويصغّرها تدريجيًا حتى لا تتجاوز
     * 300KB قبل Base64، كما يشترط النموذج الموحد حرفيًا.
     */
    private fun compressPrescriptionPhoto(source: Bitmap): String {
        var bitmap = source
        repeat(8) {
            var quality = 85
            while (quality >= 35) {
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                val bytes = stream.toByteArray()
                if (bytes.size <= ServiceProtocolLogic.MAX_PRESCRIPTION_BYTES) {
                    return Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
                quality -= 10
            }
            val nextWidth = (bitmap.width * 3 / 4).coerceAtLeast(1)
            val nextHeight = (bitmap.height * 3 / 4).coerceAtLeast(1)
            if (nextWidth == bitmap.width && nextHeight == bitmap.height) {
                return ""
            }
            bitmap = Bitmap.createScaledBitmap(bitmap, nextWidth, nextHeight, true)
        }
        return ""
    }

    /**
     * نبضة إبقاء حيًا كل 3 ثوانٍ أثناء الواجهة: عمل شبكة واحد
     * متسلسل لكل نبضة يحدّث كتالوج المقدمين والأصناف دائمًا،
     * و«طلباتي» إن كان العميل مسجلًا الدخول (فتصل أحداثها
     * وإشعاراتها وشاشة تتبعها المفتوحة أينما كان في التطبيق).
     * تبدأ في onResume وتتوقف في onPause/onDestroy فلا عمل ولا
     * تسرب في الخلفية. نبضة أثناء جلب جارٍ تُتخطى فلا تحميلان
     * متزامنان، والشاشات لا تُعاد رسمها إلا عند تغير بصمة
     * بياناتها فعليًا فلا وميض ولا قطع تمرير.
     */
    private fun startKeepAlive() {
        stopKeepAlive()
        val runnable = object : Runnable {
            override fun run() {
                // أُوقفت النبضة أو استُبدلت أو انتهى النشاط: لا عمل
                // ولا إعادة جدولة.
                if (keepAliveRunnable !== this || isFinishing || isDestroyed) return
                keepAlivePulse()
                mainHandler.postDelayed(this, KEEP_ALIVE_REFRESH_MILLIS)
            }
        }
        keepAliveRunnable = runnable
        mainHandler.postDelayed(runnable, KEEP_ALIVE_REFRESH_MILLIS)
    }

    private fun stopKeepAlive() {
        keepAliveRunnable?.let { mainHandler.removeCallbacks(it) }
        keepAliveRunnable = null
    }

    /**
     * عمل النبضة الواحد: جلب الكتالوج ثم طلباتي بالتتابع في خيط
     * خلفي واحد، فشل أحدهما لا يمنع الآخر، والنتيجة تُطبَّق على
     * الخيط الرئيسي ببصمات البيانات. إن كان جلب آخر جارٍ (يدوي
     * أو نبضة سابقة بطيئة) تُتخطى هذه النبضة كلها.
     */
    private fun keepAlivePulse() {
        if (keepAliveInFlight || providersLoading || ordersLoading) return
        keepAliveInFlight = true
        providersLoading = true
        val signedIn = settings.isSignedIn
        if (signedIn) ordersLoading = true
        var catalog: Pair<List<Provider>, List<ProviderProduct>>? = null
        var freshOrders: List<Order>? = null
        runAsync({
            val client = FirebaseClient(settings)
            try {
                catalog = client.fetchProvidersAndProducts()
            } catch (e: Exception) {
                // تعذر لحظي؛ النبضة التالية بعد 3 ثوانٍ تعيد المحاولة.
            }
            if (signedIn) {
                try {
                    freshOrders = client.fetchOrders()
                } catch (e: Exception) {
                    // كما في الكتالوج: صمت ومحاولة في النبضة التالية.
                }
            }
            local.saveSettings(settings)
            null
        }) { _ ->
            keepAliveInFlight = false
            providersLoading = false
            ordersLoading = false
            catalog?.let { applyCatalog(it) }
            freshOrders?.let { applyOrders(it, showResult = false) }
        }
    }

    /** يطبّق كتالوجًا جديدًا ولا يعيد رسم شاشة كتالوج إلا عند تغير بصمته. */
    private fun applyCatalog(fresh: Pair<List<Provider>, List<ProviderProduct>>) {
        providersLastSuccessAt = System.currentTimeMillis()
        val fingerprint =
            CatalogRefreshLogic.fingerprint(fresh.first, fresh.second)
        val changed = fingerprint != catalogFingerprint
        catalogFingerprint = fingerprint
        providers = fresh.first
        providerProducts = fresh.second
        if (changed && screenKind in listOf(
                "home", "storeList", "search", "storeDetail", "section"
            )
        ) {
            refresh()
        }
    }

    /**
     * يدمج طلبات الخادم مع المحلي وحده، ويكشف أحداثها الجديدة
     * (تغير حالة أو إسناد مندوب أو تسليم) فينبّه بها إن كانت
     * الإشعارات مفعّلة، ولا يعيد رسم «طلباتي» أو شاشة التتبع
     * المفتوحة إلا عند تغير بصمة المعروض فعليًا. أول جلب في
     * الجلسة يبذر الحالات القديمة معروفة فلا إشعار بها.
     */
    private fun applyOrders(fresh: List<Order>, showResult: Boolean) {
        val previous = if (orderEventsBaselined) orders.toList() else null
        val listBefore = OrderLogic.listFingerprint(orders)
        val detailBefore = detailFingerprintOfOpenOrder(orders)
        val serverIds = fresh.map { it.id }.toSet()
        val localOnly = orders.filter { it.id !in serverIds }
        orders = (fresh + localOnly)
            .sortedByDescending { it.createdAt }.toMutableList()
        local.saveOrders(orders)
        detectAndNotifyOrderEvents(previous)
        if (showResult) toast("تم تحديث طلباتك.")
        when {
            screenKind in listOf("orders", "storeList", "section") &&
                OrderLogic.listFingerprint(orders) != listBefore -> refresh()
            screenKind == "orderDetail" &&
                detailFingerprintOfOpenOrder(orders) != detailBefore -> refresh()
        }
    }

    /** بصمة الطلب المفتوح في شاشة التتبع ضمن قائمة، أو null إن غاب. */
    private fun detailFingerprintOfOpenOrder(list: List<Order>): Int? {
        val openId = detailOrderId ?: return null
        val open = list.firstOrNull { it.id == openId || it.serverId == openId }
            ?: return null
        return OrderLogic.detailFingerprint(open)
    }

    /**
     * يكشف أحداث الانتقال من [previous] إلى الطلبات الحالية
     * ويحدّث بصمات المعروف دائمًا (حتى والإشعارات مطفأة، فلا
     * تنفجر تنبيهات قديمة عند تفعيلها)، ولا يعرض تنبيهًا إلا
     * إن فعّلها العميل. [previous] فارغة المرجع تعني أول جلب:
     * بذر فقط بلا أحداث.
     */
    private fun detectAndNotifyOrderEvents(previous: List<Order>?) {
        val detection = OrderEventLogic.detect(
            previous, orders, knownOrderEventFingerprints
        )
        knownOrderEventFingerprints = detection.knownFingerprints
        orderEventsBaselined = true
        if (!notificationsEnabled) return
        detection.events.forEach { event ->
            val (title, body) = OrderEventLogic.message(event)
            showInAppBanner(title, body)
            postSystemNotification(event, title, body)
        }
    }

    // ---------- إشعارات الطلبات الاختيارية ----------

    /**
     * مفتاح الإشعارات في حسابي: يُحفظ في التفضيلات ويحترمه
     * التطبيق فورًا. عند التفعيل تُبذَر حالات الطلبات الحالية
     * معروفة فلا تنبيه بقديم، وتُنشأ قناة الإشعار، ويُطلب إذن
     * POST_NOTIFICATIONS وقت التشغيل على أندرويد 13+.
     */
    private fun setNotificationsEnabled(enabled: Boolean) {
        notificationsEnabled = enabled
        local.saveNotificationsEnabled(enabled)
        if (!enabled) {
            toast("أوقفنا إشعارات الطلبات.")
            return
        }
        knownOrderEventFingerprints =
            knownOrderEventFingerprints + OrderEventLogic.snapshot(orders)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.let { ensureOrderNotificationChannel(it) }
        }
        if (!requestNotificationPermissionIfNeeded()) {
            toast("فعّلنا إشعارات الطلبات، سننبهك عند أي تحديث.")
        }
    }

    /**
     * يطلب إذن الإشعارات على أندرويد 13+ إن لم يكن ممنوحًا؛
     * يعيد true إن أُطلق الطلب فتأتي النتيجة في
     * onRequestPermissionsResult.
     */
    private fun requestNotificationPermissionIfNeeded(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return false
        requestPermissions(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            NOTIFICATION_REQUEST_CODE
        )
        return true
    }

    /** نغمة الإشعار الهادئة المدمجة في التطبيق. */
    private fun orderNotificationSoundUri(): Uri = Uri.parse(
        ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + packageName +
            "/" + R.raw.notification_tone
    )

    /**
     * قناة إشعارات الطلبات (API 26+) بنغمة التطبيق؛ تُنشأ مرة
     * واحدة فصوت القناة لا يتغير بعد إنشائها من إعدادات النظام.
     */
    private fun ensureOrderNotificationChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (manager.getNotificationChannel(ORDER_NOTIFICATION_CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            ORDER_NOTIFICATION_CHANNEL_ID,
            "تحديثات الطلبات",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "تنبيه عند تغير حالة طلبك أو إسناد مندوب أو التسليم"
            setSound(
                orderNotificationSoundUri(),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * إشعار على ستار الهاتف بأيقونة التطبيق ونغمته، والضغط عليه
     * يفتح التطبيق على «طلباتي». على API 26+ الصوت من القناة،
     * وقبلها يُضبط صوت الإشعار نفسه. بلا إذن (أندرويد 13+) أو
     * والإشعارات مقفلة من النظام يُتخطى بهدوء ويبقى تنبيه
     * داخل التطبيق.
     */
    @Suppress("DEPRECATION") // منشئ Notification.Builder قبل API 26
    private fun postSystemNotification(event: OrderEvent, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager =
            getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
        if (!manager.areNotificationsEnabled()) return
        // إشعار واحد لكل طلب: تحديث لاحق يستبدل سابقه على الستار.
        val notificationId = (event.orderId.hashCode() and 0x3fffffff) + 1
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ORDERS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ensureOrderNotificationChannel(manager)
            Notification.Builder(this, ORDER_NOTIFICATION_CHANNEL_ID)
        } else {
            Notification.Builder(this)
                .setSound(orderNotificationSoundUri())
                .setPriority(Notification.PRIORITY_DEFAULT)
        }
        val notification = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        try {
            manager.notify(notificationId, notification)
        } catch (e: SecurityException) {
            // سُحب الإذن للتو؛ تنبيه داخل التطبيق ظهر على أي حال.
        }
    }

    /** بطاقة تنبيه علوية مؤقتة داخل التطبيق؛ تُعرض بالتتابع بلا إعاقة. */
    private fun showInAppBanner(title: String, body: String) {
        // طابور قصير: تنبيهات كثيرة دفعة واحدة لا تحبس الشاشة.
        while (bannerQueue.size >= 5) bannerQueue.removeAt(0)
        bannerQueue.add(title to body)
        showNextBanner()
    }

    private fun showNextBanner() {
        if (bannerShowing || bannerQueue.isEmpty()) return
        if (!::bannerHost.isInitialized) return
        bannerShowing = true
        val (title, body) = bannerQueue.removeAt(0)
        val card = cardBox(Design.GREEN_DEEP).apply {
            elevation = dp(8).toFloat()
            addView(tv(title, 15f, Design.GOLD, bold = true))
            addView(tv(body, 13f, Color.WHITE))
            addView(tv("اضغط لعرض طلباتك", 11f, Design.withAlpha(Color.WHITE, 180)))
            Design.pressable(this)
            setOnClickListener {
                dismissBanner()
                replaceRoot(Tab.ORDERS) { ordersScreen() }
            }
        }
        bannerHost.removeAllViews()
        bannerHost.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                setMargins(dp(12), dp(12), dp(12), 0)
            }
        )
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(200L).start()
        val dismiss = Runnable { dismissBanner() }
        bannerDismissRunnable = dismiss
        mainHandler.postDelayed(dismiss, BANNER_MILLIS)
    }

    private fun dismissBanner() {
        bannerDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        bannerDismissRunnable = null
        if (::bannerHost.isInitialized) bannerHost.removeAllViews()
        bannerShowing = false
        showNextBanner()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            render()
        } else if (currentTab != Tab.HOME) {
            replaceRoot(Tab.HOME) { homeScreen() }
        } else {
            super.onBackPressed()
        }
    }

    // ---------- التنقل ----------

    private fun replaceRoot(tab: Tab, builder: () -> View) {
        currentTab = tab
        stack.clear()
        stack.add(builder)
        render()
    }

    private fun go(builder: () -> View) {
        stack.add(builder)
        render()
    }

    private fun refresh() = render()

    private fun render() {
        if (memberDeleted || MemberLogic.isFrozen(memberStatus)) {
            content.removeAllViews()
            content.addView(
                frozenScreen(),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            updateNavHighlight()
            return
        }
        val builder = stack.lastOrNull() ?: return
        content.removeAllViews()
        content.addView(
            builder(),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        updateNavHighlight()
    }

    private fun bottomNav(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.GREEN_DEEP)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val tabs = listOf(
            Tab.HOME to (IconType.HOME to "الرئيسية"),
            Tab.ORDERS to (IconType.RECEIPT to "طلباتي"),
            Tab.SCHOOL to (IconType.BUS to "الترحيل"),
            Tab.ACCOUNT to (IconType.USER to "حسابي")
        )
        tabs.forEach { (tab, iconAndLabel) ->
            val (icon, label) = iconAndLabel
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(4))
                tag = label
            }
            val image = ImageView(this).apply {
                setImageDrawable(IconDrawable(icon, Color.WHITE, Design.GOLD))
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            }
            val text = tv(label, 12f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
            }
            item.addView(image)
            item.addView(text)
            Design.pressable(item)
            item.setOnClickListener {
                when (tab) {
                    Tab.HOME -> replaceRoot(Tab.HOME) { homeScreen() }
                    Tab.ORDERS -> replaceRoot(Tab.ORDERS) { ordersScreen() }
                    Tab.SCHOOL -> replaceRoot(Tab.SCHOOL) { sectionScreen(ProtocolServiceType.SCHOOL_TRANSPORT) }
                    Tab.ACCOUNT -> replaceRoot(Tab.ACCOUNT) { accountScreen() }
                }
            }
            navItems[tab] = item
            bar.addView(
                item,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        return bar
    }

    private fun updateNavHighlight() {
        navItems.forEach { (tab, item) ->
            val selected = tab == currentTab
            item.background = if (selected) {
                Design.pill(this, Design.withAlpha(Design.GOLD, 46))
            } else {
                null
            }
            item.alpha = if (selected) 1f else 0.72f
        }
    }

    // ---------- مساعدات بناء الواجهة ----------

    private fun dp(value: Int): Int = Design.dp(this, value)

    private fun tv(
        text: String,
        sizeSp: Float = 15f,
        color: Int = Design.INK,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun btn(
        text: String,
        style: Design.BtnStyle = Design.BtnStyle.PRIMARY,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        this.text = text
        textSize = 15f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(style.textColor)
        background = Design.glowButton(this@MainActivity, style)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        Design.pressable(this)
        setOnClickListener { onClick() }
    }

    private fun iconBadge(
        type: IconType,
        bg: Int,
        fg: Int,
        sizeDp: Int = 54,
        accent: Int = Design.GOLD
    ): FrameLayout {
        val frame = FrameLayout(this).apply {
            background = Design.circle(bg)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
        val image = ImageView(this).apply {
            setImageDrawable(IconDrawable(type, fg, accent))
            val pad = dp(sizeDp / 4)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(image)
        return frame
    }

    private fun cardBox(fill: Int = Design.CARD): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = Design.card(this@MainActivity, 20, fill)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(2).toFloat()
    }

    private fun sectionTitle(text: String, actionLabel: String? = null, action: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(14), dp(4), dp(8))
        }
        row.addView(
            tv(text, 18f, Design.GREEN_DEEP, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (actionLabel != null && action != null) {
            val link = tv(actionLabel, 13f, Design.GREEN, bold = true).apply {
                setPadding(dp(8), dp(6), dp(8), dp(6))
                Design.pressable(this)
                setOnClickListener { action() }
            }
            row.addView(link)
        }
        return row
    }

    private fun input(
        hint: String,
        initial: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true
    ): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        textSize = 15f
        setTextColor(Design.INK)
        setHintTextColor(Design.MUTED)
        background = Design.inputBackground(this@MainActivity)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        this.inputType = inputType
        isSingleLine = singleLine
        if (!singleLine) minLines = 2
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun spinner(options: List<String>, selectedIndex: Int = 0): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, options)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setSelection(selectedIndex.coerceIn(0, options.lastIndex.coerceAtLeast(0)))
            background = Design.inputBackground(this@MainActivity)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    /** مجموعة شرائح اختيار واحدة؛ تحدّث مظهرها والسعر دون إعادة بناء الشاشة. */
    private fun chipGroup(
        options: List<String>,
        initial: Int,
        onSelect: (Int) -> Unit
    ): LinearLayout {
        var selected = initial
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val chips = mutableListOf<TextView>()
        fun paint() {
            chips.forEachIndexed { index, chip ->
                val isSelected = index == selected
                chip.background = Design.pill(
                    this@MainActivity,
                    if (isSelected) Design.GREEN else Design.CARD,
                    if (isSelected) Design.GOLD else Design.LINE
                )
                chip.setTextColor(if (isSelected) Color.WHITE else Design.INK)
            }
        }
        options.forEachIndexed { index, label ->
            val chip = tv(label, 14f, Design.INK, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                Design.pressable(this)
                setOnClickListener {
                    selected = index
                    paint()
                    onSelect(index)
                }
            }
            chips.add(chip)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.marginStart = if (index == 0) 0 else dp(8)
            row.addView(chip, params)
        }
        paint()
        return row
    }

    private fun scrollPage(contentLayout: LinearLayout): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        addView(
            contentLayout,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun pageColumn(paddingDp: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(paddingDp), dp(12), dp(paddingDp), dp(24))
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)
        )
    }

    private fun fullWidth(view: View, topMarginDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun confirm(title: String, message: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("نعم") { _, _ -> onYes() }
            .setNegativeButton("تراجع", null)
            .show()
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("yyyy/MM/dd — HH:mm", Locale.US).format(Date(millis))

    /** شارة مرحلة بروتوكول القسم بلون يناسب انتظار القرار/التقدم. */
    private fun protocolChip(order: Order): TextView {
        val stage = ServiceProtocolLogic.effectiveStage(order)
        val needsDecision =
            ServiceProtocolLogic.clientAction(order) != ClientProtocolAction.NONE
        val (bg, fg) = when {
            needsDecision -> Design.GOLD_SOFT to Design.GOLD_DEEP
            stage == ProtocolStage.CANCELLED -> Design.RED_SOFT to Design.RED
            stage == ProtocolStage.DELIVERED || stage == ProtocolStage.COMPLETED ||
                stage == ProtocolStage.AGREEMENT_ACTIVE ||
                stage == ProtocolStage.TRIP_DELIVERED ->
                Design.GREEN_SOFT to Design.GREEN
            stage == ProtocolStage.REQUESTED ||
                stage == ProtocolStage.AVAILABILITY_CHECK ->
                Design.GOLD_SOFT to Design.GOLD_DEEP
            else -> Design.SKY_SOFT to Design.SKY
        }
        return tv(stage.label, 12f, fg, bold = true).apply {
            background = Design.pill(this@MainActivity, bg)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            gravity = Gravity.CENTER
        }
    }

    /** ينفّذ عمل شبكة في خيط خلفي؛ يعيد رسالة خطأ عربية أو null عند النجاح. */
    private fun runAsync(work: () -> String?, done: (String?) -> Unit) {
        executor.execute {
            val error = try {
                work()
            } catch (e: FirebaseException) {
                e.message ?: "حدث خطأ، حاول مجددًا."
            } catch (e: Exception) {
                "حدث خطأ غير متوقع، حاول مجددًا."
            }
            // ردّ بعد تدمير النشاط لا يلمس واجهة ميتة ولا يمسكه.
            mainHandler.post { if (!isDestroyed) done(error) }
        }
    }

    private fun newId(prefix: String): String =
        prefix + "-" + UUID.randomUUID().toString().take(8)

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(millis))

    /**
     * يفك صورة إثبات (Base64 JPEG كما كتبها المندوب في الطلب) بأمان:
     * بيانات تالفة أو فارغة أو ضخمة تعيد null بدل الانهيار، والصورة
     * الكبيرة تُصغَّر عند الفك حتى لا تستهلك ذاكرة زائدة. يقبل أيضًا
     * بادئة data URI إن وُجدت. android.util.Base64 متاح منذ API 1
     * فيعمل على minSdk 24 (بخلاف java.util.Base64 الذي يتطلب 26).
     */
    private fun decodeProofPhoto(base64: String): Bitmap? {
        return try {
            val trimmed = base64.trim()
            val cleaned = trimmed.substringAfter("base64,", trimmed)
                .replace(Regex("\\s"), "")
            if (cleaned.isEmpty() || cleaned.length > MAX_PROOF_PHOTO_BASE64_CHARS) {
                return null
            }
            val bytes = Base64.decode(cleaned, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 1600 ||
                bounds.outHeight / sample > 1600
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /** حوار يعرض صورة الإثبات كبيرة عند لمسها في شاشة التتبع. */
    private fun showProofPhotoDialog(title: String, bitmap: Bitmap) {
        val image = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = title
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(image)
            .setPositiveButton("إغلاق", null)
            .show()
    }

    /**
     * كتلة صورة إثبات واحدة: عنوانها وصورتها ووقتها، ولمس الصورة
     * يكبّرها في حوار. null إن لم توجد صورة أصلًا، ونص مهذب إن
     * وُجدت بياناتها لكن تعذّر فكها.
     */
    private fun proofPhotoBlock(title: String, base64: String, atMillis: Long): View? {
        if (base64.isBlank()) return null
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, 0)
        }
        block.addView(tv(title, 14f, Design.INK, bold = true))
        val bitmap = decodeProofPhoto(base64)
        if (bitmap != null) {
            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = title
                background = Design.card(this@MainActivity, 14, Design.GREEN_SOFT)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
                ).apply { topMargin = dp(6) }
                Design.pressable(this)
                setOnClickListener { showProofPhotoDialog(title, bitmap) }
            }
            block.addView(image)
            block.addView(
                tv("اضغط الصورة لتكبيرها", 11f, Design.MUTED)
                    .apply { gravity = Gravity.CENTER }
            )
        } else {
            block.addView(tv("تعذّر عرض هذه الصورة.", 13f, Design.MUTED))
        }
        if (atMillis > 0L) {
            block.addView(tv("وقت الصورة: ${formatDate(atMillis)}", 12f, Design.MUTED))
        }
        return block
    }

    // ---------- مقدمو الخدمة الحقيقيون ----------

    /**
     * يقرأ مقدمي الخدمة وأصنافهم من الخادم؛ الكتالوج عام للقراءة
     * فلا يشترط تسجيل الدخول. يُستدعى عند البدء والعودة للتطبيق
     * ودخول الرئيسية وقوائم المتاجر والبحث، ونبضة الإبقاء حيًا
     * كل 3 ثوانٍ لها عملها المتسلسل الخاص. لا تحميلان متزامنان
     * ولا مع نبضة جارية، ودخول الشاشات العادي مخنوق بحد 10
     * ثوانٍ من آخر نجاح. البيانات تُبدَّل على الخيط الرئيسي،
     * والشاشة لا تُعاد رسمها إلا إن تغيرت بصمة الكتالوج فعليًا.
     * الفشل لا يقفل المحاولة التالية وتبقى البيانات الحالية أو
     * التجريبية احتياطًا بصمت.
     */
    private fun loadProviders(force: Boolean = false) {
        if (!CatalogRefreshLogic.shouldLoad(
                System.currentTimeMillis(), providersLastSuccessAt,
                force, providersLoading || keepAliveInFlight
            )
        ) return
        providersLoading = true
        var loaded: Pair<List<Provider>, List<ProviderProduct>>? = null
        runAsync({
            loaded = FirebaseClient(settings).fetchProvidersAndProducts()
            local.saveSettings(settings)
            null
        }) { error ->
            providersLoading = false
            val fresh = loaded
            if (error == null && fresh != null) {
                applyCatalog(fresh)
            }
        }
    }

    /** متجر واجهة مقدم حقيقي بأصنافه المتاحة فقط. */
    private fun providerStore(provider: Provider): Store =
        provider.toStore(providerProducts)

    private fun realProvidersOfType(type: ProviderType): List<Provider> =
        providers.filter { it.type == type }

    // ---------- موقع العميل ----------

    /**
     * يلتقط موقع الجهاز بإذن الموقع وقت الاستعمال؛ عند الرفض أو
     * التعذر يعيد null فيستعمل العميل إحداثيات يدوية أو الافتراضي.
     */
    private fun requestDeviceLocation(fill: (GeoPoint?) -> Unit) {
        val granted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            fillDeviceLocation(fill)
        } else {
            pendingLocationFill = fill
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQUEST_CODE
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_REQUEST_CODE) {
            val granted = grantResults.any {
                it == PackageManager.PERMISSION_GRANTED
            }
            toast(
                if (granted) {
                    "فعّلنا إشعارات الطلبات، سننبهك عند أي تحديث."
                } else {
                    "بدون إذن الإشعارات سننبهك داخل التطبيق فقط، " +
                        "ويمكنك منح الإذن من إعدادات الهاتف."
                }
            )
            return
        }
        if (requestCode != LOCATION_REQUEST_CODE) return
        val fill = pendingLocationFill
        pendingLocationFill = null
        val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        if (granted && fill != null) {
            fillDeviceLocation(fill)
        } else {
            toast("بدون إذن الموقع سنستعمل عنوانك المكتوب، ويمكنك كتابة الإحداثيات يدويًا.")
            fill?.invoke(null)
        }
    }

    private fun fillDeviceLocation(fill: (GeoPoint?) -> Unit) {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            fill(null)
            return
        }
        try {
            val providersToTry = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (name in providersToTry) {
                val last = try {
                    manager.getLastKnownLocation(name)
                } catch (e: Exception) {
                    null
                }
                val currentBest = best
                if (last != null && (currentBest == null || last.time > currentBest.time)) {
                    best = last
                }
            }
            val fresh = best?.takeIf {
                System.currentTimeMillis() - it.time < 10 * 60_000L
            }
            if (fresh != null) {
                fill(GeoPoint(fresh.latitude, fresh.longitude))
                return
            }
            // لا موقع حديث محفوظ: ننتظر قراءة واحدة بمهلة قصيرة.
            toast("جارٍ التقاط موقعك…")
            var answered = false
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (answered) return
                    answered = true
                    stopLocationUpdates()
                    fill(GeoPoint(location.latitude, location.longitude))
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            locationListener = listener
            var requested = false
            for (name in providersToTry) {
                try {
                    if (manager.isProviderEnabled(name)) {
                        manager.requestLocationUpdates(name, 0L, 0f, listener, Looper.getMainLooper())
                        requested = true
                    }
                } catch (e: Exception) {
                    // مزود غير متاح؛ نجرب غيره.
                }
            }
            if (!requested) {
                locationListener = null
                fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                return
            }
            mainHandler.postDelayed({
                if (!answered) {
                    answered = true
                    stopLocationUpdates()
                    fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                }
            }, 8_000L)
        } catch (e: SecurityException) {
            fill(null)
        } catch (e: Exception) {
            fill(null)
        }
    }

    private fun stopLocationUpdates() {
        val listener = locationListener ?: return
        locationListener = null
        try {
            val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            manager?.removeUpdates(listener)
        } catch (e: Exception) {
            // لا شيء يلزم عند التعذر.
        }
    }

    // ---------- تتبع الطلب الحي ----------

    /**
     * يجلب أحدث نسخة من طلب واحد بكل حقوله (زر التحديث اليدوي
     * في شاشة التتبع؛ التحديث التلقائي كل 3 ثوانٍ من نبضة
     * الإبقاء حيًا عبر طلباتي). الدمج وكشف الأحداث والإشعار على
     * الخيط الرئيسي، وشاشة التتبع لا تُعاد رسمها إلا عند تغير
     * بصمتها فعليًا. لا جلب متزامن مع نبضة أو جلب طلبات آخر.
     */
    private fun refreshSingleOrder(serverId: String, showResult: Boolean) {
        if (!settings.isSignedIn || serverId.isBlank()) return
        if (ordersLoading || keepAliveInFlight) {
            if (showResult) toast("جارٍ تحديث طلبك…")
            return
        }
        ordersLoading = true
        var freshOrder: Order? = null
        runAsync({
            freshOrder = FirebaseClient(settings).fetchOrder(serverId)
            local.saveSettings(settings)
            null
        }) { error ->
            ordersLoading = false
            val fresh = freshOrder
            if (error == null && fresh != null) {
                val previous = if (orderEventsBaselined) orders.toList() else null
                val detailBefore = detailFingerprintOfOpenOrder(orders)
                val index = orders.indexOfFirst { it.serverId == serverId }
                if (index >= 0) {
                    // نحتفظ بالمعرّف المحلي حتى لا تنكسر روابط الشاشات.
                    orders[index] = fresh.copy(id = orders[index].id)
                } else {
                    orders.add(0, fresh)
                }
                local.saveOrders(orders)
                detectAndNotifyOrderEvents(previous)
                if (showResult) toast("تم تحديث طلبك.")
                // لا نعيد رسم شاشة أخرى إن غادر العميل التتبع أثناء الجلب،
                // ولا نعيد رسم التتبع إن لم يتغير المعروض فعليًا.
                if (screenKind == "orderDetail" &&
                    detailFingerprintOfOpenOrder(orders) != detailBefore
                ) {
                    refresh()
                }
            } else if (showResult && error != null) {
                toast(error)
            }
        }
    }

    private companion object {
        const val LOCATION_REQUEST_CODE = 42
        const val NOTIFICATION_REQUEST_CODE = 43
        const val PRESCRIPTION_CAMERA_REQUEST_CODE = 44
        /** نبضة الإبقاء حيًا: كتالوج وطلباتي كل 3 ثوانٍ أثناء الواجهة. */
        const val KEEP_ALIVE_REFRESH_MILLIS = 3_000L
        /** مدة بقاء بطاقة التنبيه داخل التطبيق قبل اختفائها. */
        const val BANNER_MILLIS = 4_500L
        const val ORDER_NOTIFICATION_CHANNEL_ID = "order_updates_v1"
        const val EXTRA_OPEN_ORDERS = "open_orders"
        /** حد أمان لحجم Base64 صورة الإثبات (~3MB صورة) قبل الفك. */
        const val MAX_PROOF_PHOTO_BASE64_CHARS = 4_000_000
    }

    // ---------- الشاشة الرئيسية ----------

    private fun homeScreen(): View {
        screenKind = "home"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        // الترويسة
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(18), dp(20), dp(18), dp(22))
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(iconBadge(IconType.BASKET, Design.GOLD, Design.GREEN_DEEP, 52, Design.GREEN_DEEP))
        val titleTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        titleTexts.addView(tv("خدماتنا", 26f, Color.WHITE, bold = true))
        titleTexts.addView(
            tv("مقاضيك ومطعمك وترحيل أولادك… لباب البيت", 13f, Design.GOLD)
        )
        titleRow.addView(
            titleTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(titleRow)
        header.addView(spacer(12))
        val greeting = if (profile.name.isNotBlank()) {
            "أهلًا ${profile.name}، شنو محتاج اليوم؟"
        } else {
            "أهلًا بيك، شنو محتاج اليوم؟"
        }
        header.addView(tv(greeting, 16f, Color.WHITE, bold = true))
        val areaLabel = profile.area.ifBlank { "الخرطوم — أم درمان — بحري" }
        header.addView(tv("التوصيل إلى: $areaLabel", 13f, Design.withAlpha(Color.WHITE, 200)))
        page.addView(header)

        val body = pageColumn()
        // البحث
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val searchInput = input("ابحث عن بقالة، مطعم، أو منتج…")
        searchRow.addView(
            searchInput,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val searchBtn = btn("ابحث", Design.BtnStyle.ACCENT) {
            val query = searchInput.text.toString().trim()
            if (query.isBlank()) {
                toast("اكتب كلمة للبحث أولًا.")
            } else {
                go { searchResultsScreen(query) }
            }
        }
        val searchParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        searchParams.marginStart = dp(8)
        searchRow.addView(searchBtn, searchParams)
        body.addView(searchRow)

        // الخدمات
        body.addView(sectionTitle("خدماتنا ليك"))
        // أربعة أقسام منفصلة واضحة أولًا، لكل قسم مقدموه
        // وطلباته ومراحله وحده، ثم الخدمات السريعة الأخرى.
        val services = listOf(
            ServiceTile("مطاعم", "فول، مشويات، أسماك، عصائر", IconType.CLOCHE, Design.RED_SOFT, Design.RED) {
                go { storeListScreen(ServiceType.RESTAURANT) }
            },
            ServiceTile("بقالة ومقاضي", "خضار ولحوم ومواد البيت", IconType.BASKET, Design.GREEN_SOFT, Design.GREEN) {
                go { storeListScreen(ServiceType.GROCERY) }
            },
            ServiceTile("صيدلية", "اكتب الدواء أو صوّر الروشتة", IconType.PHARMACY, Design.GREEN_SOFT, Design.GREEN) {
                go { sectionScreen(ProtocolServiceType.PHARMACY) }
            },
            ServiceTile("ترحيل مدارس", "اتفاق يومي أو أسبوعي أو شهري", IconType.BUS, Design.SKY_SOFT, Design.SKY) {
                replaceRoot(Tab.SCHOOL) {
                    sectionScreen(ProtocolServiceType.SCHOOL_TRANSPORT)
                }
            },
            ServiceTile("توصيل طرود", "من باب لباب داخل العاصمة", IconType.BOX, Design.GOLD_SOFT, Design.GOLD_DEEP) {
                go { quickServiceScreen(ServiceType.PARCEL) }
            },
            ServiceTile("خدمات منزلية", "سباكة، كهرباء، تنظيف", IconType.WRENCH, Design.VIOLET_SOFT, Design.VIOLET) {
                go { homeServicesScreen() }
            }
        )
        services.chunked(3).forEach { rowTiles ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            rowTiles.forEachIndexed { index, tile ->
                val card = cardBox().apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(8), dp(14), dp(8), dp(12))
                    Design.pressable(this)
                    setOnClickListener { tile.onClick() }
                }
                card.addView(iconBadge(tile.icon, tile.bg, tile.fg, 54))
                card.addView(spacer(8))
                card.addView(tv(tile.title, 14f, Design.INK, bold = true).apply {
                    gravity = Gravity.CENTER
                })
                card.addView(tv(tile.subtitle, 11f, Design.MUTED).apply {
                    gravity = Gravity.CENTER
                })
                val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (index > 0) params.marginStart = dp(10)
                row.addView(card, params)
            }
            body.addView(row, fullWidth(row, topMarginDp = 10))
        }

        // العروض
        body.addView(sectionTitle("عروض تستاهل"))
        val offersScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val offersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        Catalog.offers.forEachIndexed { index, offer ->
            val card = cardBox(Design.GREEN_DEEP).apply {
                layoutParams = LinearLayout.LayoutParams(dp(240), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            card.addView(tv(offer.badge, 11f, Design.GOLD, bold = true))
            card.addView(tv(offer.title, 17f, Color.WHITE, bold = true))
            card.addView(tv(offer.subtitle, 13f, Design.withAlpha(Color.WHITE, 210)))
            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                if (index > 0) setPadding(dp(10), 0, 0, 0)
            }
            wrapper.addView(card)
            offersRow.addView(wrapper)
        }
        offersScroll.addView(offersRow)
        body.addView(offersScroll)

        // مقدمو كل قسم تحت عنوان قسمه وحده لا مخلوطين؛ وإلا
        // البيانات التجريبية احتياطًا كما هي دون إرباك العميل.
        if (providers.isNotEmpty()) {
            ServiceProtocolLogic.mainSections.forEach { section ->
                val sectionProviders =
                    ServiceProtocolLogic.providersInSection(providers, section)
                if (sectionProviders.isNotEmpty()) {
                    body.addView(sectionTitle(section.label))
                    sectionProviders.forEach { provider ->
                        val card = providerCard(provider)
                        body.addView(card, fullWidth(card, topMarginDp = 10))
                    }
                }
            }
            val otherProviders = ServiceProtocolLogic.providersInSection(
                providers, ProtocolServiceType.OTHER
            )
            if (otherProviders.isNotEmpty()) {
                body.addView(sectionTitle(ProtocolServiceType.OTHER.label))
                otherProviders.forEach { provider ->
                    val card = providerCard(provider)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        } else {
            // التجريبي احتياطًا، مجمعًا بقسميه أيضًا لا مخلوطًا.
            body.addView(sectionTitle("مطاعم قريبة منك", "كل المطاعم") {
                go { storeListScreen(ServiceType.RESTAURANT) }
            })
            Catalog.restaurants.sortedByDescending { it.rating }.take(3)
                .forEach { store ->
                    val card = storeCard(store)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            body.addView(sectionTitle("بقالة ومقاضي قريبة منك", "كل البقالات") {
                go { storeListScreen(ServiceType.GROCERY) }
            })
            Catalog.groceryStores.sortedByDescending { it.rating }.take(3)
                .forEach { store ->
                    val card = storeCard(store)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
        }

        page.addView(scrollPage(body))
        return page
    }

    private data class ServiceTile(
        val title: String,
        val subtitle: String,
        val icon: IconType,
        val bg: Int,
        val fg: Int,
        val onClick: () -> Unit
    )

    /**
     * بطاقة مقدم خدمة حقيقي بكل تفاصيله التي أضافها: النوع والوصف
     * والحي والعنوان والهاتف ورسوم التوصيل والحد الأدنى، وشارة
     * مفتوح/مغلق. تفتح صفحته بأصنافه وموقعه على الخريطة.
     */
    private fun providerCard(provider: Provider): View {
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val (icon, colors) = orderIcon(provider.type.serviceType)
        row.addView(iconBadge(icon, colors.first, colors.second, 56))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(provider.name, 16f, Design.INK, bold = true))
        texts.addView(tv(provider.type.label, 12f, Design.GREEN, bold = true))
        if (provider.description.isNotBlank()) {
            texts.addView(tv(provider.description, 13f, Design.MUTED))
        }
        val place = listOf(provider.district, provider.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (place.isNotBlank()) {
            texts.addView(tv(place, 12f, Design.MUTED))
        }
        if (provider.phone.isNotBlank()) {
            texts.addView(tv("الهاتف: ${provider.phone}", 12f, Design.MUTED))
        }
        if (provider.type != ProviderType.SCHOOL_TRANSPORT) {
            texts.addView(
                tv(
                    "توصيل ${Pricing.formatSdg(provider.deliveryFee)} • " +
                        "الحد الأدنى ${Pricing.formatSdg(provider.minOrder)}",
                    12f, Design.MUTED
                )
            )
        }
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val openChip = tv(
            if (provider.open) "مفتوح الآن" else "مغلق",
            12f,
            if (provider.open) Design.GREEN else Design.RED,
            bold = true
        ).apply {
            background = Design.pill(
                this@MainActivity,
                if (provider.open) Design.GREEN_SOFT else Design.RED_SOFT
            )
            setPadding(dp(12), dp(5), dp(12), dp(5))
            gravity = Gravity.CENTER
        }
        row.addView(openChip)
        card.addView(row)
        if (!provider.open) card.alpha = 0.75f
        Design.pressable(card)
        card.setOnClickListener { openProvider(provider) }
        return card
    }

    /** يفتح مقدمًا في قسمه وحده: سلة للمطعم/البقالة، ونموذج للصيدلية/الترحيل. */
    private fun openProvider(provider: Provider) {
        when (ServiceProtocolLogic.sectionOf(provider)) {
            ProtocolServiceType.PHARMACY -> go { pharmacyFormScreen(provider) }
            ProtocolServiceType.SCHOOL_TRANSPORT -> go { schoolFormScreen(provider) }
            else -> go { storeDetailScreen(providerStore(provider)) }
        }
    }

    private fun storeCard(store: Store): View {
        store.provider?.let { return providerCard(it) }
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val isGrocery = store.type == ServiceType.GROCERY
        row.addView(
            iconBadge(
                if (isGrocery) IconType.BASKET else IconType.CLOCHE,
                if (isGrocery) Design.GREEN_SOFT else Design.RED_SOFT,
                if (isGrocery) Design.GREEN else Design.RED,
                56
            )
        )
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(store.name, 16f, Design.INK, bold = true))
        texts.addView(tv(store.tagline, 13f, Design.MUTED))
        texts.addView(
            tv(
                "${store.area} • ${store.deliveryMinutes} دقيقة • توصيل ${Pricing.formatSdg(store.deliveryFee)}",
                12f, Design.MUTED
            )
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val rating = tv("★ ${store.rating}", 14f, Design.GOLD_DEEP, bold = true).apply {
            background = Design.pill(this@MainActivity, Design.GOLD_SOFT)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        row.addView(rating)
        card.addView(row)
        Design.pressable(card)
        card.setOnClickListener { go { storeDetailScreen(store) } }
        return card
    }

    private fun screenHeader(title: String, subtitle: String = ""): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(14), dp(16), dp(18), dp(20))
        }
        val back = tv("›", 30f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = Design.circle(Design.withAlpha(Color.WHITE, 40))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            Design.pressable(this)
            setOnClickListener { onBackPressed() }
        }
        header.addView(back)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(title, 20f, Color.WHITE, bold = true))
        if (subtitle.isNotBlank()) {
            texts.addView(tv(subtitle, 13f, Design.GOLD))
        }
        header.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return header
    }

    private fun searchResultsScreen(query: String): View {
        screenKind = "search"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(screenHeader("نتائج البحث", "عن: $query"))
        val body = pageColumn()
        val matchingProviders = providers.filter { provider ->
            provider.name.contains(query) || provider.district.contains(query) ||
                provider.description.contains(query) ||
                providerProducts.any {
                    it.providerId == provider.id && it.available && it.name.contains(query)
                }
        }
        matchingProviders.forEach { provider ->
            val card = providerCard(provider)
            body.addView(card, fullWidth(card, topMarginDp = 10))
            providerProducts
                .filter { it.providerId == provider.id && it.available && it.name.contains(query) }
                .take(3)
                .forEach { product ->
                    body.addView(
                        tv(
                            "• ${product.name} — ${Pricing.formatSdg(product.price)} في ${provider.name}",
                            13f, Design.MUTED
                        ).apply { setPadding(dp(10), dp(4), dp(10), 0) }
                    )
                }
        }
        val matchingStores = Catalog.allStores.filter { store ->
            store.name.contains(query) || store.area.contains(query) ||
                store.products.any { it.name.contains(query) }
        }
        if (matchingStores.isEmpty() && matchingProviders.isEmpty()) {
            body.addView(spacer(24))
            body.addView(tv("ما لقينا نتائج عن «$query». جرّب كلمة تانية.", 15f, Design.MUTED).apply {
                gravity = Gravity.CENTER
            })
        } else {
            matchingStores.forEach { store ->
                body.addView(storeCard(store), fullWidth(storeCard(store), topMarginDp = 10))
                val hits = store.products.filter { it.name.contains(query) }.take(3)
                hits.forEach { product ->
                    body.addView(
                        tv(
                            "• ${product.name} — ${Pricing.formatSdg(product.price)} / ${product.unit} في ${store.name}",
                            13f, Design.MUTED
                        ).apply { setPadding(dp(10), dp(4), dp(10), 0) }
                    )
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    // ---------- المتاجر والمنتجات ----------

    private fun storeListScreen(type: ServiceType): View {
        screenKind = "storeList"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val isGrocery = type == ServiceType.GROCERY
        page.addView(
            screenHeader(
                if (isGrocery) "المقاضي والبقالات" else "المطاعم",
                if (isGrocery) "اختر بقالة وابدأ طلبك" else "اختر مطعمًا واطلب أكلك"
            )
        )
        val body = pageColumn()
        // مقدمون حقيقيون من هذا النوع إن وجدوا؛ وإلا التجريبي احتياطًا.
        val realType = if (isGrocery) ProviderType.GROCERY else ProviderType.RESTAURANT
        val real = realProvidersOfType(realType)
        if (real.isNotEmpty()) {
            real.forEach { provider ->
                val card = providerCard(provider)
                body.addView(card, fullWidth(card, topMarginDp = 10))
            }
        } else {
            val stores = if (isGrocery) Catalog.groceryStores else Catalog.restaurants
            stores.forEach { store ->
                val card = storeCard(store)
                body.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }
        // طلبات هذا القسم ومراحلها فقط تحت مقدميه.
        val section = if (isGrocery) {
            ProtocolServiceType.GROCERY
        } else {
            ProtocolServiceType.RESTAURANT
        }
        appendSectionOrders(body, section)
        page.addView(scrollPage(body))
        return page
    }

    /** يضيف طلبات قسم واحد بمراحلها إلى جسم شاشة قسمه. */
    private fun appendSectionOrders(body: LinearLayout, section: ProtocolServiceType) {
        val sectionOrders = ServiceProtocolLogic.ordersInSection(orders, section)
        body.addView(sectionTitle("طلباتي — ${section.label}"))
        if (sectionOrders.isEmpty()) {
            body.addView(
                tv("لسه ما عندك طلبات في قسم ${section.label}.", 13f, Design.MUTED)
            )
        } else {
            sectionOrders.forEach { order ->
                val card = orderCard(order)
                body.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }
    }

    private fun storeDetailScreen(inputStore: Store): View {
        screenKind = "storeDetail"
        // أحدث بيانات المقدم وأصنافه إن وصل تحديث بعد فتح الشاشة.
        val freshProvider = inputStore.provider?.let { captured ->
            providers.firstOrNull { it.id == captured.id } ?: captured
        }
        val store = if (freshProvider != null) {
            providerStore(freshProvider)
        } else {
            inputStore
        }
        val provider = store.provider
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            screenHeader(
                store.name,
                if (provider != null) {
                    listOf(provider.type.label, provider.district)
                        .filter { it.isNotBlank() }.joinToString(" • ")
                } else {
                    "${store.area} • ★ ${store.rating} • ${store.deliveryMinutes} دقيقة"
                }
            )
        )

        val body = pageColumn()
        val info = cardBox(Design.GOLD_SOFT)
        if (provider != null) {
            // كل تفاصيل المقدم كما أضافها هو.
            info.addView(
                tv(
                    if (provider.open) "مفتوح الآن ويستقبل الطلبات" else "مغلق الآن، لا يمكن الطلب منه",
                    14f,
                    if (provider.open) Design.GREEN else Design.RED,
                    bold = true
                )
            )
            if (provider.description.isNotBlank()) {
                info.addView(tv(provider.description, 14f, Design.INK))
            }
            val place = listOf(provider.district, provider.address)
                .filter { it.isNotBlank() }.joinToString(" — ")
            if (place.isNotBlank()) info.addView(tv("العنوان: $place", 13f, Design.MUTED))
            if (provider.phone.isNotBlank()) {
                info.addView(tv("الهاتف: ${provider.phone}", 13f, Design.MUTED))
            }
            info.addView(
                tv(
                    "رسوم التوصيل ${Pricing.formatSdg(provider.deliveryFee)} • " +
                        "الحد الأدنى للطلب ${Pricing.formatSdg(provider.minOrder)}",
                    13f, Design.MUTED
                )
            )
        } else {
            info.addView(tv(store.tagline, 14f, Design.INK, bold = true))
            info.addView(
                tv(
                    "رسوم التوصيل ${Pricing.formatSdg(store.deliveryFee)} • الحد الأدنى ${Pricing.formatSdg(store.minOrder)} • " +
                        "توصيل مجاني فوق ${Pricing.formatSdg(Cart.FREE_DELIVERY_THRESHOLD)}",
                    13f, Design.MUTED
                )
            )
        }
        body.addView(info, fullWidth(info))

        // موقع المقدم على خريطة مرسومة، وموقع العميل إن عُرف.
        if (provider != null && provider.hasLocation) {
            val markers = mutableListOf(
                MapMarker(provider.location, provider.name, MapMarkerKind.PROVIDER)
            )
            val route = mutableListOf(provider.location)
            if (profile.hasLocation) {
                val customer = GeoPoint(profile.latitude, profile.longitude)
                markers.add(MapMarker(customer, "موقعك", MapMarkerKind.CUSTOMER))
                route.add(customer)
            }
            val map = DrawnMapView(this, markers, route)
            body.addView(map, fullWidth(map, topMarginDp = 12))
        }
        if (provider != null && store.products.isEmpty()) {
            body.addView(spacer(16))
            body.addView(
                tv("لا توجد أصناف متاحة عند هذا المقدم حاليًا.", 14f, Design.MUTED)
                    .apply { gravity = Gravity.CENTER }
            )
        }

        val productsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val cartBarBox = FrameLayout(this)

        fun renderCartBar() {
            cartBarBox.removeAllViews()
            if (store.isOpen && !cart.isEmpty && cart.store?.id == store.id) {
                val bar = btn(
                    "عرض السلة • ${cart.itemCount} صنف • ${Pricing.formatSdg(cart.total)}",
                    Design.BtnStyle.ACCENT
                ) { go { checkoutScreen() } }
                val params = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(dp(16), dp(8), dp(16), dp(12))
                cartBarBox.addView(bar, params)
            }
        }

        fun renderProducts(category: String?) {
            productsBox.removeAllViews()
            val visible = store.products.filter { category == null || it.category == category }
            visible.forEach { product ->
                val card = cardBox()
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                texts.addView(tv(product.name, 15f, Design.INK, bold = true))
                if (product.description.isNotBlank()) {
                    texts.addView(tv(product.description, 12f, Design.MUTED))
                }
                texts.addView(
                    tv(
                        if (product.unit.isBlank()) {
                            Pricing.formatSdg(product.price)
                        } else {
                            "${Pricing.formatSdg(product.price)} / ${product.unit}"
                        },
                        14f, Design.GREEN, bold = true
                    )
                )
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (store.isOpen) {
                    row.addView(qtyStepper(store, product.id) {
                        renderProducts(category)
                        renderCartBar()
                    })
                } else {
                    // المقدم المغلق لا يُطلب منه.
                    row.addView(
                        tv("مغلق", 12f, Design.RED, bold = true).apply {
                            background = Design.pill(this@MainActivity, Design.RED_SOFT)
                            setPadding(dp(12), dp(5), dp(12), dp(5))
                        }
                    )
                }
                card.addView(row)
                productsBox.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }

        val categories = listOf<String?>(null) + store.products.map { it.category }.distinct()
        var selectedCategory: String? = null
        val chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(12), 0, dp(2))
        }
        val chipViews = mutableListOf<Pair<String?, TextView>>()
        fun paintChips() {
            chipViews.forEach { (category, chip) ->
                val isSelected = category == selectedCategory
                chip.background = Design.pill(
                    this@MainActivity,
                    if (isSelected) Design.GREEN else Design.CARD,
                    if (isSelected) Design.GOLD else Design.LINE
                )
                chip.setTextColor(if (isSelected) Color.WHITE else Design.INK)
            }
        }
        categories.forEach { category ->
            val chip = tv(category ?: "الكل", 13f, Design.INK, bold = true).apply {
                setPadding(dp(16), dp(9), dp(16), dp(9))
                Design.pressable(this)
                setOnClickListener {
                    selectedCategory = category
                    paintChips()
                    renderProducts(category)
                }
            }
            chipViews.add(category to chip)
            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, dp(8), 0)
            }
            wrapper.addView(chip)
            chipsRow.addView(wrapper)
        }
        paintChips()
        chipsScroll.addView(chipsRow)
        body.addView(chipsScroll)
        body.addView(productsBox)
        renderProducts(null)

        page.addView(
            scrollPage(body),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        page.addView(cartBarBox)
        renderCartBar()
        return page
    }

    /** عدّاد كمية + / − مرتبط بالسلة. */
    private fun qtyStepper(store: Store, productId: String, onChanged: () -> Unit): View {
        val product = store.products.first { it.id == productId }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun roundButton(label: String, filled: Boolean, onClick: () -> Unit): TextView =
            tv(label, 20f, if (filled) Color.WHITE else Design.GREEN, bold = true).apply {
                gravity = Gravity.CENTER
                background = Design.circle(
                    if (filled) Design.GREEN else Design.GREEN_SOFT,
                    if (filled) Design.GOLD else Design.LINE,
                    1, this@MainActivity
                )
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                Design.pressable(this)
                setOnClickListener { onClick() }
            }
        val quantity = if (cart.store?.id == store.id) cart.quantityOf(productId) else 0
        if (quantity == 0) {
            row.addView(roundButton("+", filled = true) {
                val cleared = cart.add(store, product)
                if (cleared) toast("بدأنا سلة جديدة من ${store.name}، لأن الطلب من متجر واحد.")
                onChanged()
            })
        } else {
            row.addView(roundButton("+", filled = true) {
                cart.add(store, product)
                onChanged()
            })
            row.addView(tv("$quantity", 16f, Design.INK, bold = true).apply {
                gravity = Gravity.CENTER
                minWidth = dp(36)
            })
            row.addView(roundButton("−", filled = false) {
                cart.decrement(productId)
                onChanged()
            })
        }
        return row
    }

    // ---------- السلة وإتمام الطلب ----------

    private fun checkoutScreen(): View {
        screenKind = "checkout"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val store = cart.store
        page.addView(screenHeader("سلة الطلب", store?.name ?: ""))
        val body = pageColumn()

        if (store == null || cart.isEmpty) {
            body.addView(spacer(24))
            body.addView(tv("السلة فارغة. ارجع واختر أصنافك أولًا.", 15f, Design.MUTED).apply {
                gravity = Gravity.CENTER
            })
            page.addView(scrollPage(body))
            return page
        }

        val linesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val summaryBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        lateinit var confirmButton: Button

        fun renderSummary() {
            summaryBox.removeAllViews()
            val card = cardBox()
            fun summaryRow(label: String, value: String, bold: Boolean = false, color: Int = Design.INK) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(0, dp(3), 0, dp(3))
                }
                row.addView(
                    tv(label, 14f, Design.MUTED, bold),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(tv(value, 14f, color, bold))
                card.addView(row)
            }
            summaryRow("المجموع الفرعي", Pricing.formatSdg(cart.subtotal))
            summaryRow(
                "رسوم التوصيل",
                if (cart.deliveryFee == 0L) "مجاني" else Pricing.formatSdg(cart.deliveryFee),
                color = if (cart.deliveryFee == 0L) Design.GREEN else Design.INK
            )
            if (!store.isRealProvider && cart.deliveryFee > 0) {
                val remaining = Cart.FREE_DELIVERY_THRESHOLD - cart.subtotal
                card.addView(
                    tv(
                        "أضف ${Pricing.formatSdg(remaining)} ليصير التوصيل مجانيًا.",
                        12f, Design.GOLD_DEEP, bold = true
                    )
                )
            }
            summaryRow("الإجمالي عند الاستلام", Pricing.formatSdg(cart.total), bold = true, color = Design.GREEN_DEEP)
            if (!cart.meetsMinOrder && !cart.isEmpty) {
                card.addView(
                    tv(
                        "الحد الأدنى للطلب ${Pricing.formatSdg(store.minOrder)}، باقي ${Pricing.formatSdg(cart.missingForMinOrder)}.",
                        13f, Design.RED, bold = true
                    )
                )
            }
            summaryBox.addView(card, fullWidth(card, topMarginDp = 12))
            confirmButton.text = "تأكيد الطلب • ${Pricing.formatSdg(cart.total)}"
            confirmButton.isEnabled = cart.meetsMinOrder
            confirmButton.alpha = if (cart.meetsMinOrder) 1f else 0.45f
        }

        fun renderLines() {
            linesBox.removeAllViews()
            cart.lines.forEach { item ->
                val card = cardBox()
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                texts.addView(tv(item.product.name, 15f, Design.INK, bold = true))
                texts.addView(
                    tv(
                        "${Pricing.formatSdg(item.product.price)} × ${item.quantity} = ${Pricing.formatSdg(item.lineTotal)}",
                        13f, Design.MUTED
                    )
                )
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(qtyStepper(store, item.product.id) {
                    if (cart.isEmpty) refresh() else {
                        renderLines()
                        renderSummary()
                    }
                })
                card.addView(row)
                linesBox.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }

        body.addView(sectionTitle("أصنافك من ${store.name}"))
        body.addView(linesBox)
        renderLines()
        body.addView(summaryBox)

        body.addView(sectionTitle("عنوان التوصيل"))
        val defaultAddress = listOf(profile.area, profile.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        val addressInput = input("الحي، الشارع، أقرب علامة…", defaultAddress)
        body.addView(addressInput, fullWidth(addressInput))
        val phoneInput = input(
            "رقم الهاتف للتواصل", profile.phone,
            InputType.TYPE_CLASS_PHONE
        )
        body.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))
        val notesInput = input("ملاحظات (اختياري): بدون بصل، اتصل عند الوصول…", "", singleLine = false)
        body.addView(notesInput, fullWidth(notesInput, topMarginDp = 10))

        // موقع العميل: التقاط من الجهاز بإذنه، أو إحداثيات يدوية
        // اختيارية، أو وسط الخرطوم افتراضيًا مع الحي والعنوان.
        body.addView(sectionTitle("موقعك على الخريطة"))
        val districtInput = input("الحي", profile.area)
        body.addView(districtInput, fullWidth(districtInput))
        val coordRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val latInput = input(
            "خط العرض (اختياري)",
            if (profile.hasLocation) profile.latitude.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        val lngInput = input(
            "خط الطول (اختياري)",
            if (profile.hasLocation) profile.longitude.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        coordRow.addView(
            latInput,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val lngParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lngParams.marginStart = dp(10)
        coordRow.addView(lngInput, lngParams)
        body.addView(coordRow, fullWidth(coordRow, topMarginDp = 10))
        val locateButton = btn("استخدم موقعي الحالي", Design.BtnStyle.SOFT) {
            requestDeviceLocation { point ->
                if (point != null && point.isValid) {
                    latInput.setText(point.lat.toString())
                    lngInput.setText(point.lng.toString())
                    profile.latitude = point.lat
                    profile.longitude = point.lng
                    local.saveProfile(profile)
                    toast("تم التقاط موقعك.")
                } else {
                    toast("تعذر التقاط الموقع، اكتب الإحداثيات يدويًا أو اتركها وسنستعمل عنوانك.")
                }
            }
        }
        body.addView(locateButton, fullWidth(locateButton, topMarginDp = 10))
        body.addView(spacer(8))
        body.addView(
            tv(
                "الموقع يساعد المندوب يصلك بسرعة. إن تركته فارغًا نعتمد على حيّك وعنوانك المكتوب.",
                12f, Design.MUTED
            )
        )
        body.addView(spacer(8))
        body.addView(
            tv("الدفع نقدًا عند الاستلام، أو تحويل بنكي ينسّقه معك المندوب.", 13f, Design.MUTED)
        )

        confirmButton = btn("تأكيد الطلب • ${Pricing.formatSdg(cart.total)}") {
            val address = addressInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            val district = districtInput.text.toString().trim()
            val latText = latInput.text.toString().trim()
            val lngText = lngInput.text.toString().trim()
            val manualLat = latText.toDoubleOrNull()
            val manualLng = lngText.toDoubleOrNull()
            val manualPoint = if (manualLat != null && manualLng != null) {
                GeoPoint(manualLat, manualLng)
            } else {
                null
            }
            val provider = store.provider
            when {
                !canPlaceOrdersOrWarn() -> Unit
                provider != null && !provider.open ->
                    toast("هذا المقدم مغلق الآن، اختر مقدمًا مفتوحًا.")
                provider != null && !settings.isSignedIn ->
                    toast("سجّل الدخول من حسابي أولًا حتى يصل طلبك إلى ${provider.name}.")
                !cart.meetsMinOrder -> toast("أكمل الحد الأدنى للطلب أولًا.")
                address.isBlank() -> toast("اكتب عنوان التوصيل.")
                phone.length < 9 -> toast("اكتب رقم هاتف صحيح للتواصل.")
                (latText.isNotBlank() || lngText.isNotBlank()) &&
                    (manualPoint == null || !manualPoint.isValid) ->
                    toast("الإحداثيات غير صحيحة، راجعها أو اتركها فارغة.")
                else -> {
                    // موقع العميل: يدوي/ملتقط، وإلا وسط الخرطوم افتراضيًا.
                    val customerPoint = manualPoint ?: GeoPoint.KHARTOUM
                    val now = System.currentTimeMillis()
                    val lines = cart.toOrderLines()
                    val order = Order(
                        id = newId("ORD"),
                        type = store.type,
                        title = store.name,
                        lines = lines,
                        subtotal = cart.subtotal,
                        // رسوم المقدم الحقيقي كما حددها هو.
                        deliveryFee = cart.deliveryFee,
                        total = cart.total,
                        address = address,
                        phone = phone,
                        notes = notesInput.text.toString().trim(),
                        createdAt = now,
                        status = OrderStatus.PENDING,
                        customerName = profile.name,
                        customerDistrict = district.ifBlank { profile.area },
                        customerLat = customerPoint.lat,
                        customerLng = customerPoint.lng,
                        providerId = provider?.id ?: "",
                        providerName = provider?.name ?: store.name,
                        providerType = provider?.type?.serverValue ?: "",
                        providerDistrict = provider?.district ?: store.area,
                        providerAddress = provider?.address ?: "",
                        providerPhone = provider?.phone ?: "",
                        providerLat = provider?.lat ?: 0.0,
                        providerLng = provider?.lng ?: 0.0,
                        itemsText = OrderLogic.itemsText(lines),
                        updatedAt = now,
                        serviceType = (provider?.type?.serverValue
                            ?: if (store.type == ServiceType.GROCERY) {
                                ProtocolServiceType.GROCERY.serverValue
                            } else {
                                ProtocolServiceType.RESTAURANT.serverValue
                            }),
                        protocolStage = ProtocolStage.REQUESTED.serverValue
                    )
                    ordersSectionFilter =
                        if (store.type == ServiceType.GROCERY) {
                            ProtocolServiceType.GROCERY
                        } else {
                            ProtocolServiceType.RESTAURANT
                        }
                    if (manualPoint != null) {
                        profile.latitude = manualPoint.lat
                        profile.longitude = manualPoint.lng
                    }
                    if (district.isNotBlank()) profile.area = district
                    profile.address = address
                    profile.phone = phone
                    local.saveProfile(profile)
                    cart.clear()
                    submitOrder(order)
                }
            }
        }
        body.addView(confirmButton, fullWidth(confirmButton, topMarginDp = 16))
        renderSummary()

        page.addView(scrollPage(body))
        return page
    }

    /** يحفظ الطلب ويرسله لحساب العميل إن كان مسجلًا. */
    private fun submitOrder(order: Order) {
        if (!canPlaceOrdersOrWarn()) return
        orders.add(0, order)
        local.saveOrders(orders)
        if (settings.isSignedIn) {
            toast("استلمنا طلبك، جارٍ تأكيده…")
            runAsync({
                val serverId = FirebaseClient(settings).createOrder(order)
                order.serverId = serverId
                local.saveSettings(settings)
                local.saveOrders(orders)
                null
            }) { error ->
                if (error == null) {
                    toast("تم استلام طلبك بنجاح.")
                } else {
                    toast("طلبك محفوظ على الجهاز، وسنؤكده عند عودة الاتصال.")
                }
            }
        } else {
            toast("استلمنا طلبك وحفظناه على الجهاز. سجّل الدخول من حسابي لحفظه في حسابك.")
        }
        replaceRoot(Tab.ORDERS) { ordersScreen() }
    }

    // ---------- الخدمات السريعة ----------

    private fun homeServicesScreen(): View {
        screenKind = "homeServices"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(screenHeader("الخدمات المنزلية", "فنيين موثوقين من أهل الحي"))
        val body = pageColumn()
        val options = listOf(
            Triple("سباكة", "تسريبات، مواسير، خزانات، حمامات", IconType.WRENCH),
            Triple("كهرباء", "أعطال، تركيبات، مولدات وطاقة شمسية", IconType.SPARKLE),
            Triple("تنظيف منازل", "تنظيف عميق أو دوري بالساعة", IconType.LEAF)
        )
        options.forEach { (title, subtitle, icon) ->
            val card = cardBox()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(iconBadge(icon, Design.VIOLET_SOFT, Design.VIOLET, 56))
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(12), 0, 0, 0)
            }
            texts.addView(tv(title, 16f, Design.INK, bold = true))
            texts.addView(tv(subtitle, 13f, Design.MUTED))
            row.addView(
                texts,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            card.addView(row)
            Design.pressable(card)
            val type = if (title == "تنظيف منازل") ServiceType.CLEANING else ServiceType.HOME_SERVICE
            card.setOnClickListener { go { quickServiceScreen(type, title) } }
            body.addView(card, fullWidth(card, topMarginDp = 10))
        }
        page.addView(scrollPage(body))
        return page
    }

    /** رسم تقديري مبدئي للخدمات السريعة يؤكده المنسق قبل التنفيذ. */
    private fun quickServiceFee(type: ServiceType): Long = when (type) {
        ServiceType.PARCEL -> 3_000L
        ServiceType.PHARMACY -> 2_000L
        ServiceType.HOME_SERVICE -> 5_000L
        ServiceType.CLEANING -> 15_000L
        else -> 0L
    }

    private fun quickServiceScreen(type: ServiceType, specificTitle: String? = null): View {
        screenKind = "quickService"
        val title = specificTitle ?: type.label
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val subtitle = when (type) {
            ServiceType.PARCEL -> "نستلم الطرد ونوصله داخل العاصمة"
            ServiceType.PHARMACY -> "اكتب الدواء أو ارفع وصفك، ونوصله لبابك"
            ServiceType.CLEANING -> "فريق تنظيف موثوق بموعد يناسبك"
            else -> "صف العطل وسيتواصل معك الفني"
        }
        page.addView(screenHeader(title, subtitle))
        val body = pageColumn()

        val fee = quickServiceFee(type)
        val feeCard = cardBox(Design.GOLD_SOFT)
        feeCard.addView(
            tv(
                "الرسم التقديري المبدئي ${Pricing.formatSdg(fee)}، ويؤكده المنسق معك هاتفيًا قبل التنفيذ حسب التفاصيل والمسافة.",
                13f, Design.INK
            )
        )
        body.addView(feeCard, fullWidth(feeCard))

        body.addView(sectionTitle("تفاصيل الطلب"))
        val descHint = when (type) {
            ServiceType.PARCEL -> "شنو الطرد؟ ومن أين إلى أين؟"
            ServiceType.PHARMACY -> "اسم الدواء والجرعة، أو صف ما تحتاجه…"
            ServiceType.CLEANING -> "كم غرفة؟ وتنظيف عميق أم عادي؟"
            else -> "صف العطل بالتفصيل…"
        }
        val descInput = input(descHint, "", singleLine = false)
        body.addView(descInput, fullWidth(descInput))
        val defaultAddress = listOf(profile.area, profile.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        val addressInput = input("العنوان بالتفصيل", defaultAddress)
        body.addView(addressInput, fullWidth(addressInput, topMarginDp = 10))
        val timeInput = input("الموعد المناسب (مثال: اليوم بعد المغرب)")
        body.addView(timeInput, fullWidth(timeInput, topMarginDp = 10))
        val phoneInput = input("رقم الهاتف", profile.phone, InputType.TYPE_CLASS_PHONE)
        body.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))

        val confirmButton = btn("إرسال الطلب") {
            val description = descInput.text.toString().trim()
            val address = addressInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            when {
                description.isBlank() -> toast("اكتب تفاصيل الطلب أولًا.")
                address.isBlank() -> toast("اكتب العنوان.")
                phone.length < 9 -> toast("اكتب رقم هاتف صحيح.")
                else -> {
                    val timeNote = timeInput.text.toString().trim()
                    val now = System.currentTimeMillis()
                    val lines = listOf(OrderLine(description, 1, fee))
                    val customerPoint = if (profile.hasLocation) {
                        GeoPoint(profile.latitude, profile.longitude)
                    } else {
                        GeoPoint.KHARTOUM
                    }
                    val order = Order(
                        id = newId("SRV"),
                        type = type,
                        title = title,
                        lines = lines,
                        subtotal = fee,
                        deliveryFee = 0L,
                        total = fee,
                        address = address,
                        phone = phone,
                        notes = if (timeNote.isBlank()) "" else "الموعد المناسب: $timeNote",
                        createdAt = now,
                        status = OrderStatus.PENDING,
                        customerName = profile.name,
                        customerDistrict = profile.area,
                        customerLat = customerPoint.lat,
                        customerLng = customerPoint.lng,
                        providerName = title,
                        itemsText = OrderLogic.itemsText(lines),
                        updatedAt = now,
                        serviceType = if (type == ServiceType.PHARMACY) {
                            ProtocolServiceType.PHARMACY.serverValue
                        } else {
                            ProtocolServiceType.OTHER.serverValue
                        },
                        protocolStage = if (type == ServiceType.PHARMACY) {
                            ProtocolStage.AVAILABILITY_CHECK.serverValue
                        } else {
                            ProtocolStage.REQUESTED.serverValue
                        }
                    )
                    ordersSectionFilter =
                        if (type == ServiceType.PHARMACY) {
                            ProtocolServiceType.PHARMACY
                        } else {
                            ProtocolServiceType.OTHER
                        }
                    submitOrder(order)
                }
            }
        }
        body.addView(confirmButton, fullWidth(confirmButton, topMarginDp = 16))
        page.addView(scrollPage(body))
        return page
    }

    // ---------- قسما الصيدلية وترحيل المدارس ----------

    /**
     * شاشة قسم الصيدلية أو ترحيل المدارس وحده: مقدموه فقط،
     * وطلباتي فيه بمراحلها فقط، وزر طلب جديد بنموذج قسمه.
     * حجوزات الترحيل القديمة (school_bookings) تبقى معروضة
     * في قسم الترحيل حتى لا تضيع، والجديد كله طلبات orders.
     */
    private fun sectionScreen(section: ProtocolServiceType): View {
        screenKind = "section"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            screenHeader(
                section.label,
                if (section == ProtocolServiceType.PHARMACY) {
                    "اكتب الدواء أو صوّر الروشتة، والصيدلية تؤكد التوفر والسعر"
                } else {
                    "اتفاق يومي أو أسبوعي أو شهري، وتتبع رحلة اليوم"
                }
            )
        )
        val body = pageColumn()
        val newButton = btn(
            if (section == ProtocolServiceType.PHARMACY) {
                "طلب دواء جديد"
            } else {
                "طلب حجز ترحيل جديد"
            },
            Design.BtnStyle.ACCENT
        ) {
            if (section == ProtocolServiceType.PHARMACY) {
                go { pharmacyFormScreen() }
            } else {
                go { schoolFormScreen() }
            }
        }
        body.addView(newButton, fullWidth(newButton, topMarginDp = 4))
        body.addView(sectionTitle("مقدمو ${section.label}"))
        val sectionProviders = ServiceProtocolLogic.providersInSection(providers, section)
        if (sectionProviders.isEmpty()) {
            body.addView(
                tv(
                    "لسه ما في مقدمين مسجلين في قسم ${section.label}. " +
                        "جرّب بعد قليل، فالقائمة تتحدث تلقائيًا.",
                    13f, Design.MUTED
                )
            )
        } else {
            sectionProviders.forEach { provider ->
                val card = providerCard(provider)
                body.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }
        appendSectionOrders(body, section)
        if (section == ProtocolServiceType.SCHOOL_TRANSPORT && bookings.isNotEmpty()) {
            body.addView(sectionTitle("حجوزات سابقة", "تحديث") { refreshBookings() })
            bookings.forEach { booking ->
                val card = bookingCard(booking)
                body.addView(card, fullWidth(card, topMarginDp = 10))
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    /**
     * نموذج طلب صيدلية لمقدم صيدلية مختار: كتابة الدواء أو
     * تصوير الروشتة بالكاميرا (مضغوطة ≤300KB)، ويُنشأ الطلب
     * في orders بمرحلة فحص التوفر حتى تؤكد الصيدلية السعر.
     */
    private fun pharmacyFormScreen(preselected: Provider? = null): View {
        screenKind = "pharmacyForm"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(screenHeader("طلب دواء", "الصيدلية تؤكد التوفر والسعر قبل التحضير"))
        val body = pageColumn()
        val pharmacies = ServiceProtocolLogic.providersInSection(
            providers, ProtocolServiceType.PHARMACY
        )
        if (pharmacies.isEmpty()) {
            // شاشة قائمة لا نموذج، فتتحدث عند وصول الكتالوج.
            screenKind = "section"
            body.addView(spacer(16))
            body.addView(
                tv(
                    "لسه ما في صيدليات مسجلة. جرّب بعد قليل، " +
                        "فالقائمة تتحدث تلقائيًا كل 3 ثوانٍ.",
                    14f, Design.MUTED
                ).apply { gravity = Gravity.CENTER }
            )
            page.addView(scrollPage(body))
            return page
        }
        body.addView(tv("اختر الصيدلية", 13f, Design.MUTED, bold = true))
        val providerSpinner = spinner(
            pharmacies.map {
                it.name + if (it.district.isNotBlank()) " — ${it.district}" else ""
            },
            pharmacies.indexOfFirst { it.id == preselected?.id }.coerceAtLeast(0)
        )
        body.addView(providerSpinner, fullWidth(providerSpinner, topMarginDp = 4))
        val productsText = tv("", 12f, Design.MUTED)
        fun updateProductsText() {
            val provider = pharmacies[providerSpinner.selectedItemPosition]
            val names = providerProducts
                .filter { it.providerId == provider.id && it.available }
                .take(8)
                .joinToString("، ") { "${it.name} (${Pricing.formatSdg(it.price)})" }
            productsText.text =
                if (names.isBlank()) "" else "من أصنافها: $names"
        }
        providerSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) = updateProductsText()

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }
        body.addView(productsText, fullWidth(productsText, topMarginDp = 6))
        updateProductsText()

        body.addView(sectionTitle("الدواء أو الروشتة"))
        val medicineInput = input(
            "اسم الدواء والجرعة والكمية… (أو صوّر الروشتة تحت)",
            "",
            singleLine = false
        )
        body.addView(medicineInput, fullWidth(medicineInput))
        var prescriptionPhoto = ""
        val photoStatus = tv("ما صورت روشتة بعد.", 12f, Design.MUTED)
        val photoPreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "صورة الروشتة"
            background = Design.card(this@MainActivity, 14, Design.GREEN_SOFT)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
            ).apply { topMargin = dp(8) }
            visibility = View.GONE
        }
        lateinit var removePhotoButton: Button
        removePhotoButton = btn("حذف صورة الروشتة", Design.BtnStyle.GHOST) {
            prescriptionPhoto = ""
            photoPreview.visibility = View.GONE
            photoStatus.text = "ما صورت روشتة بعد."
            removePhotoButton.visibility = View.GONE
        }
        removePhotoButton.visibility = View.GONE
        val cameraButton = btn("صوّر الروشتة بالكاميرا", Design.BtnStyle.SOFT) {
            capturePrescriptionPhoto { encoded ->
                if (encoded.isNotBlank() &&
                    ServiceProtocolLogic.prescriptionWithinLimit(encoded)
                ) {
                    prescriptionPhoto = encoded
                    photoStatus.text = "تم تصوير الروشتة وضغطها، جاهزة للإرسال."
                    decodeProofPhoto(encoded)?.let { bitmap ->
                        photoPreview.setImageBitmap(bitmap)
                        photoPreview.visibility = View.VISIBLE
                    }
                    removePhotoButton.visibility = View.VISIBLE
                } else if (encoded.isNotBlank()) {
                    toast("الصورة كبيرة، قرّب الكاميرا من الروشتة وصوّرها مرة أخرى.")
                }
            }
        }
        body.addView(cameraButton, fullWidth(cameraButton, topMarginDp = 10))
        body.addView(photoStatus, fullWidth(photoStatus, topMarginDp = 6))
        body.addView(photoPreview)
        body.addView(removePhotoButton, fullWidth(removePhotoButton, topMarginDp = 8))

        body.addView(sectionTitle("عنوان التوصيل"))
        val districtInput = input("الحي", profile.area)
        body.addView(districtInput, fullWidth(districtInput))
        val defaultAddress = listOf(profile.area, profile.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        val addressInput = input("العنوان بالتفصيل", defaultAddress)
        body.addView(addressInput, fullWidth(addressInput, topMarginDp = 10))
        val phoneInput = input("رقم الهاتف", profile.phone, InputType.TYPE_CLASS_PHONE)
        body.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))
        val notesInput = input("ملاحظات (اختياري)", "", singleLine = false)
        body.addView(notesInput, fullWidth(notesInput, topMarginDp = 10))
        body.addView(spacer(8))
        body.addView(
            tv(
                "بعد الإرسال تتأكد الصيدلية من التوفر وتؤكد السعر أو تعرض بديلًا، " +
                    "ولن يبدأ التحضير إلا بعد تأكيدك.",
                12f, Design.MUTED
            )
        )

        val confirmButton = btn("إرسال طلب الدواء", Design.BtnStyle.ACCENT) {
            val provider = pharmacies[providerSpinner.selectedItemPosition]
            val medicine = medicineInput.text.toString().trim()
            val address = addressInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            when {
                !canPlaceOrdersOrWarn() -> Unit
                !provider.open ->
                    toast("هذه الصيدلية مغلقة الآن، اختر صيدلية مفتوحة.")
                !settings.isSignedIn ->
                    toast("سجّل الدخول من حسابي أولًا حتى يصل طلبك إلى ${provider.name}.")
                medicine.isBlank() && prescriptionPhoto.isBlank() ->
                    toast("اكتب اسم الدواء أو صوّر الروشتة أولًا.")
                address.isBlank() -> toast("اكتب عنوان التوصيل.")
                phone.length < 9 -> toast("اكتب رقم هاتف صحيح.")
                else -> {
                    val now = System.currentTimeMillis()
                    val customerPoint = if (profile.hasLocation) {
                        GeoPoint(profile.latitude, profile.longitude)
                    } else {
                        GeoPoint.KHARTOUM
                    }
                    val lineName = medicine.ifBlank { "روشتة مصورة" }
                    val lines = listOf(OrderLine(lineName, 1, 0L))
                    val order = Order(
                        id = newId("PHR"),
                        type = ServiceType.PHARMACY,
                        title = provider.name,
                        lines = lines,
                        subtotal = 0L,
                        deliveryFee = provider.deliveryFee,
                        total = provider.deliveryFee,
                        address = address,
                        phone = phone,
                        notes = notesInput.text.toString().trim(),
                        createdAt = now,
                        status = OrderStatus.PENDING,
                        customerName = profile.name,
                        customerDistrict = districtInput.text.toString().trim()
                            .ifBlank { profile.area },
                        customerLat = customerPoint.lat,
                        customerLng = customerPoint.lng,
                        providerId = provider.id,
                        providerName = provider.name,
                        providerType = provider.type.serverValue,
                        providerDistrict = provider.district,
                        providerAddress = provider.address,
                        providerPhone = provider.phone,
                        providerLat = provider.lat,
                        providerLng = provider.lng,
                        itemsText = lineName,
                        updatedAt = now,
                        serviceType = ProtocolServiceType.PHARMACY.serverValue,
                        protocolStage = ProtocolStage.AVAILABILITY_CHECK.serverValue,
                        prescriptionPhoto = prescriptionPhoto
                    )
                    profile.address = address
                    profile.phone = phone
                    local.saveProfile(profile)
                    ordersSectionFilter = ProtocolServiceType.PHARMACY
                    submitOrder(order)
                }
            }
        }
        body.addView(confirmButton, fullWidth(confirmButton, topMarginDp = 16))
        page.addView(scrollPage(body))
        return page
    }

    /**
     * نموذج طلب حجز ترحيل مدارس لمقدم ترحيل مختار من القائمة:
     * الطالب والمدرسة والحي والعنوان ونوع الاتفاق ووقتا
     * الذهاب والعودة. يُنشأ في orders بحالة pending ومرحلة
     * requested حتى يعرض المقدم اتفاقه فيؤكده العميل أو يرفضه.
     */
    private fun schoolFormScreen(preselected: Provider? = null): View {
        screenKind = "schoolForm"
        loadProviders()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            screenHeader("طلب حجز ترحيل", "المقدم يعرض اتفاقه، وأنت تؤكده أو ترفضه")
        )
        val body = pageColumn()
        val transporters = ServiceProtocolLogic.providersInSection(
            providers, ProtocolServiceType.SCHOOL_TRANSPORT
        )
        if (transporters.isEmpty()) {
            screenKind = "section"
            body.addView(spacer(16))
            body.addView(
                tv(
                    "لسه ما في مقدمي ترحيل مدارس مسجلين. جرّب بعد قليل، " +
                        "فالقائمة تتحدث تلقائيًا كل 3 ثوانٍ.",
                    14f, Design.MUTED
                ).apply { gravity = Gravity.CENTER }
            )
            page.addView(scrollPage(body))
            return page
        }
        body.addView(tv("اختر مقدم الترحيل", 13f, Design.MUTED, bold = true))
        val providerSpinner = spinner(
            transporters.map {
                it.name + if (it.district.isNotBlank()) " — ${it.district}" else ""
            },
            transporters.indexOfFirst { it.id == preselected?.id }.coerceAtLeast(0)
        )
        body.addView(providerSpinner, fullWidth(providerSpinner, topMarginDp = 4))

        body.addView(sectionTitle("بيانات الطالب والمدرسة"))
        val studentInput = input("اسم الطالب")
        body.addView(studentInput, fullWidth(studentInput))
        body.addView(spacer(10))
        body.addView(tv("المدرسة", 13f, Design.MUTED, bold = true))
        val schoolSpinner = spinner(Catalog.schools)
        body.addView(schoolSpinner, fullWidth(schoolSpinner, topMarginDp = 4))
        val customSchoolInput = input("أو اكتب اسم مدرسة أخرى (اختياري)")
        body.addView(customSchoolInput, fullWidth(customSchoolInput, topMarginDp = 10))
        body.addView(spacer(10))
        body.addView(tv("الحي", 13f, Design.MUTED, bold = true))
        val areaIndex = Catalog.areas.indexOf(profile.area).coerceAtLeast(0)
        val areaSpinner = spinner(Catalog.areas, areaIndex)
        body.addView(areaSpinner, fullWidth(areaSpinner, topMarginDp = 4))
        val addressInput = input(
            "العنوان ونقطة الركوب (أقرب علامة للبيت)",
            profile.address
        )
        body.addView(addressInput, fullWidth(addressInput, topMarginDp = 10))

        var agreement = AgreementType.MONTHLY
        var direction = TripDirection.BOTH
        var days = 5
        val priceText = tv("", 17f, Design.GREEN_DEEP, bold = true).apply {
            gravity = Gravity.CENTER
        }
        fun estimate(): Long {
            val area = Catalog.areas[areaSpinner.selectedItemPosition]
            val plan = when (agreement) {
                AgreementType.DAILY -> SchoolPlan.DAILY
                AgreementType.WEEKLY -> SchoolPlan.WEEKLY
                AgreementType.MONTHLY -> SchoolPlan.MONTHLY
            }
            return Pricing.schoolEstimate(
                plan, direction, days, Catalog.distanceFactor(area)
            )
        }
        fun updatePrice() {
            priceText.text =
                "السعر التقديري: ${Pricing.formatSdg(estimate())} / ${agreement.label}"
        }
        areaSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) = updatePrice()

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }

        body.addView(spacer(12))
        body.addView(tv("نوع الاتفاق", 13f, Design.MUTED, bold = true))
        val agreementChips = chipGroup(
            listOf(
                AgreementType.DAILY.label,
                AgreementType.WEEKLY.label,
                AgreementType.MONTHLY.label
            ),
            2
        ) { index ->
            agreement = listOf(
                AgreementType.DAILY, AgreementType.WEEKLY, AgreementType.MONTHLY
            )[index]
            updatePrice()
        }
        body.addView(agreementChips, fullWidth(agreementChips, topMarginDp = 4))
        body.addView(spacer(12))
        body.addView(tv("الاتجاه", 13f, Design.MUTED, bold = true))
        val directionChips = chipGroup(
            listOf(
                TripDirection.BOTH.label,
                TripDirection.TO_SCHOOL.label,
                TripDirection.FROM_SCHOOL.label
            ),
            0
        ) { index ->
            direction = listOf(
                TripDirection.BOTH, TripDirection.TO_SCHOOL, TripDirection.FROM_SCHOOL
            )[index]
            updatePrice()
        }
        body.addView(directionChips, fullWidth(directionChips, topMarginDp = 4))

        body.addView(spacer(12))
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        daysRow.addView(
            tv("أيام الدراسة في الأسبوع", 14f, Design.INK, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val daysLabel = tv("$days", 17f, Design.INK, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(40)
        }
        fun daysButton(label: String, delta: Int): TextView =
            tv(label, 20f, Design.GREEN, bold = true).apply {
                gravity = Gravity.CENTER
                background = Design.circle(Design.GREEN_SOFT, Design.LINE, 1, this@MainActivity)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                Design.pressable(this)
                setOnClickListener {
                    days = (days + delta).coerceIn(1, 7)
                    daysLabel.text = "$days"
                    updatePrice()
                }
            }
        daysRow.addView(daysButton("+", 1))
        daysRow.addView(daysLabel)
        daysRow.addView(daysButton("−", -1))
        body.addView(daysRow)

        body.addView(sectionTitle("وقتا الذهاب والعودة"))
        val pickupTimeInput = input("وقت الذهاب (مثال: 06:30 صباحًا)")
        body.addView(pickupTimeInput, fullWidth(pickupTimeInput))
        val returnTimeInput = input("وقت العودة (مثال: 02:30 ظهرًا)")
        body.addView(returnTimeInput, fullWidth(returnTimeInput, topMarginDp = 10))

        val priceCard = cardBox(Design.GOLD_SOFT)
        priceCard.addView(priceText)
        priceCard.addView(
            tv(
                "سعر تقديري حسب الحي والأيام؛ السعر النهائي والفترة والسائق " +
                    "يصلونك في عرض اتفاق من المقدم لتأكيده أو رفضه.",
                12f, Design.MUTED
            ).apply { gravity = Gravity.CENTER }
        )
        body.addView(priceCard, fullWidth(priceCard, topMarginDp = 14))
        updatePrice()

        val phoneInput = input(
            "رقم هاتف ولي الأمر", profile.phone, InputType.TYPE_CLASS_PHONE
        )
        body.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 12))
        val notesInput = input("ملاحظات (اختياري)", "", singleLine = false)
        body.addView(notesInput, fullWidth(notesInput, topMarginDp = 10))

        val confirmButton = btn("إرسال طلب الحجز", Design.BtnStyle.ACCENT) {
            val provider = transporters[providerSpinner.selectedItemPosition]
            val student = studentInput.text.toString().trim()
            val school = customSchoolInput.text.toString().trim()
                .ifBlank { Catalog.schools[schoolSpinner.selectedItemPosition] }
            val address = addressInput.text.toString().trim()
            val pickupTime = pickupTimeInput.text.toString().trim()
            val returnTime = returnTimeInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            when {
                !canPlaceOrdersOrWarn() -> Unit
                !provider.open ->
                    toast("مقدم الترحيل هذا مغلق الآن، اختر مقدمًا مفتوحًا.")
                !settings.isSignedIn ->
                    toast("سجّل الدخول من حسابي أولًا حتى يصل طلبك إلى ${provider.name}.")
                student.isBlank() -> toast("اكتب اسم الطالب.")
                address.isBlank() -> toast("اكتب العنوان ونقطة الركوب.")
                pickupTime.isBlank() -> toast("اكتب وقت الذهاب.")
                returnTime.isBlank() -> toast("اكتب وقت العودة.")
                phone.length < 9 -> toast("اكتب رقم هاتف صحيح.")
                else -> {
                    val area = Catalog.areas[areaSpinner.selectedItemPosition]
                    val now = System.currentTimeMillis()
                    val customerPoint = if (profile.hasLocation) {
                        GeoPoint(profile.latitude, profile.longitude)
                    } else {
                        GeoPoint.KHARTOUM
                    }
                    val estimate = estimate()
                    val summary = "ترحيل $student إلى $school — " +
                        "اتفاق ${agreement.label}، ${direction.label}، " +
                        "$days أيام أسبوعيًا، ذهاب $pickupTime وعودة $returnTime"
                    val lines = listOf(OrderLine(summary, 1, estimate))
                    val userNotes = notesInput.text.toString().trim()
                    val order = Order(
                        id = newId("BUS"),
                        type = ServiceType.SCHOOL_TRANSPORT,
                        title = provider.name,
                        lines = lines,
                        subtotal = estimate,
                        deliveryFee = 0L,
                        total = estimate,
                        address = address,
                        phone = phone,
                        notes = userNotes,
                        createdAt = now,
                        status = OrderStatus.PENDING,
                        customerName = profile.name,
                        customerDistrict = area,
                        customerLat = customerPoint.lat,
                        customerLng = customerPoint.lng,
                        providerId = provider.id,
                        providerName = provider.name,
                        providerType = provider.type.serverValue,
                        providerDistrict = provider.district,
                        providerAddress = provider.address,
                        providerPhone = provider.phone,
                        providerLat = provider.lat,
                        providerLng = provider.lng,
                        itemsText = summary,
                        updatedAt = now,
                        serviceType = ProtocolServiceType.SCHOOL_TRANSPORT.serverValue,
                        protocolStage = ProtocolStage.REQUESTED.serverValue,
                        agreementType = agreement.serverValue,
                        pickupTime = pickupTime,
                        returnTime = returnTime,
                        studentName = student,
                        schoolName = school
                    )
                    profile.area = area
                    profile.address = address
                    profile.phone = phone
                    local.saveProfile(profile)
                    ordersSectionFilter = ProtocolServiceType.SCHOOL_TRANSPORT
                    submitOrder(order)
                }
            }
        }
        body.addView(confirmButton, fullWidth(confirmButton, topMarginDp = 16))
        page.addView(scrollPage(body))
        return page
    }

    private fun bookingCard(booking: SchoolBooking): View {
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(iconBadge(IconType.BUS, Design.SKY_SOFT, Design.SKY, 50))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(booking.studentName, 16f, Design.INK, bold = true))
        texts.addView(tv(booking.school, 13f, Design.MUTED))
        texts.addView(
            tv(
                "${booking.area} • ${booking.direction.label} • ${booking.daysPerWeek} أيام • ${booking.plan.label}",
                12f, Design.MUTED
            )
        )
        texts.addView(
            tv(
                "${Pricing.formatSdg(booking.price)} / ${booking.plan.label} • ${formatDate(booking.createdAt)}",
                12f, Design.GREEN, bold = true
            )
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val status = booking.statusLabel()
        val (bg, fg) = when (status) {
            "مؤكد" -> Design.GREEN_SOFT to Design.GREEN
            "ملغي" -> Design.RED_SOFT to Design.RED
            else -> Design.GOLD_SOFT to Design.GOLD_DEEP
        }
        row.addView(tv(status, 12f, fg, bold = true).apply {
            background = Design.pill(this@MainActivity, bg)
            setPadding(dp(12), dp(5), dp(12), dp(5))
        })
        card.addView(row)
        if (!booking.cancelled) {
            val cancel = btn("إلغاء الحجز", Design.BtnStyle.GHOST) {
                confirm("إلغاء الحجز", "متأكد من إلغاء ترحيل ${booking.studentName}؟") {
                    booking.cancelled = true
                    local.saveBookings(bookings)
                    if (settings.isSignedIn && booking.serverId.isNotBlank()) {
                        runAsync({
                            FirebaseClient(settings).updateBookingCancelled(booking.serverId)
                            local.saveSettings(settings)
                            null
                        }) { error ->
                            if (error != null) toast("أُلغي على الجهاز، وسيُحدَّث حسابك عند عودة الاتصال.")
                        }
                    }
                    toast("تم إلغاء الحجز.")
                    refresh()
                }
            }
            card.addView(cancel, fullWidth(cancel, topMarginDp = 10))
        }
        return card
    }

    private fun refreshBookings() {
        if (!settings.isSignedIn) {
            toast("سجّل الدخول من حسابي أولًا.")
            return
        }
        toast("جارٍ تحديث حجوزاتك…")
        runAsync({
            val serverBookings = FirebaseClient(settings).fetchBookings()
            local.saveSettings(settings)
            val serverIds = serverBookings.map { it.id }.toSet()
            val localOnly = bookings.filter { it.id !in serverIds }
            bookings = (serverBookings + localOnly)
                .sortedByDescending { it.createdAt }.toMutableList()
            local.saveBookings(bookings)
            null
        }) { error ->
            if (error == null) {
                toast("تم تحديث حجوزاتك.")
                refresh()
            } else {
                toast(error)
            }
        }
    }

    // ---------- طلباتي ----------

    private fun ordersScreen(): View {
        screenKind = "orders"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(18), dp(20), dp(18), dp(22))
        }
        header.addView(tv("طلباتي", 24f, Color.WHITE, bold = true))
        header.addView(
            tv(
                if (settings.isSignedIn) {
                    "طلباتك محفوظة في حسابك وتظهر على أي جهاز"
                } else {
                    "سجّل الدخول من حسابي لحفظ طلباتك في حسابك"
                },
                13f, Design.GOLD
            )
        )
        page.addView(header)

        val body = pageColumn()
        if (settings.isSignedIn) {
            val refreshButton = btn("تحديث طلباتي", Design.BtnStyle.SOFT) {
                refreshOrders()
            }
            body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 4))
        }
        // مصفاة بنفس أقسام الخدمات: الكل مجمعة، أو قسم وحده.
        body.addView(sectionFilterChips())
        val filter = ordersSectionFilter
        if (orders.isEmpty()) {
            body.addView(spacer(28))
            body.addView(iconBadge(IconType.RECEIPT, Design.SAND, Design.GOLD_DEEP, 84).apply {
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            })
            body.addView(spacer(12))
            body.addView(tv("لسه ما عندك طلبات. أول طلب عليك، والباقي علينا.", 15f, Design.MUTED).apply {
                gravity = Gravity.CENTER
            })
            val startButton = btn("اطلب مقاضيك الآن") {
                go { storeListScreen(ServiceType.GROCERY) }
            }
            body.addView(startButton, fullWidth(startButton, topMarginDp = 16))
        } else if (filter != null) {
            val sectionOrders = ServiceProtocolLogic.ordersInSection(orders, filter)
            body.addView(sectionTitle("طلباتي — ${filter.label}"))
            if (sectionOrders.isEmpty()) {
                body.addView(
                    tv(
                        "لسه ما عندك طلبات في قسم ${filter.label}.",
                        14f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
            } else {
                sectionOrders.forEach { order ->
                    val card = orderCard(order)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        } else {
            // الكل: مجمعة تحت عناوين أقسامها، كل قسم بطلباته فقط.
            val sections = ServiceProtocolLogic.mainSections +
                ProtocolServiceType.OTHER
            sections.forEach { section ->
                val sectionOrders =
                    ServiceProtocolLogic.ordersInSection(orders, section)
                if (sectionOrders.isNotEmpty()) {
                    body.addView(sectionTitle(section.label))
                    sectionOrders.forEach { order ->
                        val card = orderCard(order)
                        body.addView(card, fullWidth(card, topMarginDp = 10))
                    }
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    /** شرائح مصفاة «طلباتي» بنفس الأقسام، قابلة للتمرير أفقيًا. */
    private fun sectionFilterChips(): View {
        val options: List<Pair<String, ProtocolServiceType?>> =
            listOf("الكل" to null) +
                ServiceProtocolLogic.mainSections.map { it.label to it } +
                listOf(ProtocolServiceType.OTHER.label to ProtocolServiceType.OTHER)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, dp(2))
        }
        options.forEachIndexed { index, (label, section) ->
            val selected = ordersSectionFilter == section
            val chip = tv(
                label, 13f,
                if (selected) Color.WHITE else Design.INK,
                bold = true
            ).apply {
                gravity = Gravity.CENTER
                background = Design.pill(
                    this@MainActivity,
                    if (selected) Design.GREEN else Design.CARD,
                    if (selected) Design.GOLD else Design.LINE
                )
                setPadding(dp(14), dp(9), dp(14), dp(9))
                Design.pressable(this)
                setOnClickListener {
                    ordersSectionFilter = section
                    refresh()
                }
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (index > 0) params.marginStart = dp(8)
            row.addView(chip, params)
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(row)
        }
    }

    private fun orderIcon(type: ServiceType): Pair<IconType, Pair<Int, Int>> = when (type) {
        ServiceType.GROCERY -> IconType.BASKET to (Design.GREEN_SOFT to Design.GREEN)
        ServiceType.RESTAURANT -> IconType.CLOCHE to (Design.RED_SOFT to Design.RED)
        ServiceType.PARCEL -> IconType.BOX to (Design.GOLD_SOFT to Design.GOLD_DEEP)
        ServiceType.PHARMACY -> IconType.PHARMACY to (Design.GREEN_SOFT to Design.GREEN)
        ServiceType.SCHOOL_TRANSPORT -> IconType.BUS to (Design.SKY_SOFT to Design.SKY)
        ServiceType.HOME_SERVICE -> IconType.WRENCH to (Design.VIOLET_SOFT to Design.VIOLET)
        ServiceType.CLEANING -> IconType.LEAF to (Design.SKY_SOFT to Design.SKY)
        ServiceType.OTHER -> IconType.BOX to (Design.SAND to Design.GOLD_DEEP)
    }

    private fun orderCard(order: Order): View {
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val (icon, colors) = orderIcon(
            when (ServiceProtocolLogic.sectionOf(order)) {
                ProtocolServiceType.RESTAURANT -> ServiceType.RESTAURANT
                ProtocolServiceType.GROCERY -> ServiceType.GROCERY
                ProtocolServiceType.PHARMACY -> ServiceType.PHARMACY
                ProtocolServiceType.SCHOOL_TRANSPORT -> ServiceType.SCHOOL_TRANSPORT
                ProtocolServiceType.OTHER -> order.type
            }
        )
        row.addView(iconBadge(icon, colors.first, colors.second, 52))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        val section = ServiceProtocolLogic.sectionOf(order)
        texts.addView(tv(order.title, 16f, Design.INK, bold = true))
        texts.addView(
            tv("${section.label} • ${formatDate(order.createdAt)}", 12f, Design.MUTED)
        )
        if (section == ProtocolServiceType.SCHOOL_TRANSPORT &&
            order.studentName.isNotBlank()
        ) {
            texts.addView(
                tv(
                    "الطالب: ${order.studentName}" +
                        if (order.schoolName.isNotBlank()) {
                            " — ${order.schoolName}"
                        } else {
                            ""
                        },
                    12f, Design.MUTED
                )
            )
        }
        if (order.driverName.isNotBlank()) {
            texts.addView(
                tv("السائق: ${order.driverName}", 12f, Design.GOLD_DEEP, bold = true)
            )
        } else if (order.hasCourier) {
            texts.addView(
                tv("المندوب: ${order.courierName}", 12f, Design.GOLD_DEEP, bold = true)
            )
        }
        if (ServiceProtocolLogic.clientAction(order) != ClientProtocolAction.NONE) {
            texts.addView(
                tv("يحتاج تأكيدك — افتح الطلب", 12f, Design.RED, bold = true)
            )
        }
        val displayPrice = when {
            order.agreementPrice > 0L -> order.agreementPrice
            order.confirmedPrice > 0L -> order.confirmedPrice + order.deliveryFee
            else -> order.total
        }
        texts.addView(
            tv(Pricing.formatSdg(displayPrice), 14f, Design.GREEN, bold = true)
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(protocolChip(order))
        card.addView(row)
        Design.pressable(card)
        val orderId = order.id
        card.setOnClickListener { go { orderDetailScreen(orderId) } }
        return card
    }

    /**
     * شاشة تتبع طلب واحد: خط مراحل عربي بأوقاتها، بيانات المقدم
     * والمندوب وصورتا إثبات الاستلام والتسليم بوقتيهما عند وجودهما،
     * وخريطة مرسومة بموقع المقدم والعميل والمندوب الحي
     * وخط المسار. تحديث يدوي، وتلقائي كل 3 ثوانٍ من نبضة
     * الإبقاء حيًا ما دامت الواجهة ظاهرة، بلا إعادة رسم إلا
     * عند تغير بصمة المعروض.
     * تُفتح بالمعرّف حتى يعكس إعادة الرسم أحدث نسخة من الخادم.
     */
    private fun orderDetailScreen(orderId: String): View {
        screenKind = "orderDetail"
        detailOrderId = orderId
        val order = orders.firstOrNull { it.id == orderId }
            ?: orders.firstOrNull { it.serverId == orderId }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        if (order == null) {
            page.addView(screenHeader("طلباتي"))
            val body = pageColumn()
            body.addView(spacer(24))
            body.addView(
                tv("هذا الطلب لم يعد موجودًا.", 15f, Design.MUTED)
                    .apply { gravity = Gravity.CENTER }
            )
            page.addView(scrollPage(body))
            return page
        }
        page.addView(
            screenHeader(
                order.title.ifBlank { "طلبك" },
                "${ServiceProtocolLogic.sectionOf(order).label} • ${formatDate(order.createdAt)}"
            )
        )
        val body = pageColumn()
        val status = order.effectiveStatus()

        // زر تحديث التتبع من الخادم
        if (settings.isSignedIn && order.serverId.isNotBlank()) {
            val refreshButton = btn("تحديث التتبع", Design.BtnStyle.SOFT) {
                refreshSingleOrder(order.serverId, showResult = true)
            }
            body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 4))
        }

        // خط مراحل بروتوكول قسم هذا الطلب وحده
        val section = ServiceProtocolLogic.sectionOf(order)
        val timelineCard = cardBox()
        timelineCard.addView(
            tv("تتبع الطلب — ${section.label}", 16f, Design.GREEN_DEEP, bold = true)
        )
        if (status == OrderStatus.CANCELLED) {
            timelineCard.addView(tv("هذا الطلب ملغي.", 14f, Design.RED, bold = true))
            if (order.cancelReason.isNotBlank()) {
                timelineCard.addView(
                    tv("سبب الإلغاء: ${order.cancelReason}", 13f, Design.MUTED)
                )
            }
            if (order.cancelledAt > 0L) {
                timelineCard.addView(
                    tv("وقت الإلغاء: ${formatDate(order.cancelledAt)}", 13f, Design.MUTED)
                )
            }
        } else {
            val stages = ServiceProtocolLogic.stagesFor(order)
            stages.forEachIndexed { index, stage ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, dp(6))
                }
                val dot = tv(if (stage.reached) "✓" else "•", 14f, Color.WHITE, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = Design.circle(
                        if (stage.reached) Design.GREEN else Design.LINE,
                        if (stage.current) Design.GOLD else Color.TRANSPARENT,
                        if (stage.current) 2 else 1, this@MainActivity
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                }
                row.addView(dot)
                val stageTexts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(dp(10), 0, 0, 0)
                }
                stageTexts.addView(
                    tv(
                        stage.label, 14f,
                        if (stage.reached) Design.INK else Design.MUTED,
                        bold = stage.current
                    )
                )
                val stageAt = when (stage.stage) {
                    ProtocolStage.REQUESTED,
                    ProtocolStage.AVAILABILITY_CHECK -> order.createdAt
                    ProtocolStage.AGREEMENT_ACTIVE,
                    ProtocolStage.PRICE_CONFIRMED -> order.acceptedAt
                    ProtocolStage.PREPARING -> order.preparingAt
                    ProtocolStage.READY, ProtocolStage.TRIP_READY -> order.readyAt
                    ProtocolStage.PICKED_UP,
                    ProtocolStage.TRIP_PICKED_UP -> order.pickedUpAt
                    ProtocolStage.ON_THE_WAY,
                    ProtocolStage.RETURNING -> order.onTheWayAt
                    ProtocolStage.DELIVERED, ProtocolStage.TRIP_DELIVERED,
                    ProtocolStage.COMPLETED -> order.deliveredAt
                    else -> 0L
                }
                if (stageAt > 0L && stage.reached) {
                    stageTexts.addView(tv(formatDate(stageAt), 12f, Design.MUTED))
                }
                row.addView(
                    stageTexts,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                if (stage.current) {
                    row.addView(
                        tv("الآن", 11f, Design.GOLD_DEEP, bold = true).apply {
                            background = Design.pill(this@MainActivity, Design.GOLD_SOFT)
                            setPadding(dp(10), dp(4), dp(10), dp(4))
                        }
                    )
                }
                timelineCard.addView(row)
                if (index < stages.lastIndex) {
                    timelineCard.addView(
                        View(this).apply {
                            setBackgroundColor(
                                if (stage.reached && stages[index + 1].reached) {
                                    Design.GREEN
                                } else {
                                    Design.LINE
                                }
                            )
                            layoutParams = LinearLayout.LayoutParams(dp(3), dp(14)).apply {
                                marginStart = dp(13)
                            }
                        }
                    )
                }
            }
        }
        body.addView(timelineCard, fullWidth(timelineCard, topMarginDp = 12))

        // تفاصيل بروتوكول القسم وقرار العميل المنتظر إن وجد
        protocolDetailsCard(order)?.let { card ->
            body.addView(card, fullWidth(card, topMarginDp = 12))
        }
        protocolActionCard(order)?.let { card ->
            body.addView(card, fullWidth(card, topMarginDp = 12))
        }

        // خريطة التتبع: المقدم والعميل والمندوب الحي وخط المسار
        val markers = mutableListOf<MapMarker>()
        val route = mutableListOf<GeoPoint>()
        if (order.hasProviderLocation) {
            val point = GeoPoint(order.providerLat, order.providerLng)
            markers.add(
                MapMarker(
                    point,
                    order.providerName.ifBlank { "المقدم" },
                    MapMarkerKind.PROVIDER
                )
            )
            route.add(point)
        }
        if (order.hasCourierLocation) {
            val point = GeoPoint(order.courierLat, order.courierLng)
            markers.add(
                MapMarker(
                    point,
                    order.courierName.ifBlank { "المندوب" },
                    MapMarkerKind.COURIER
                )
            )
            route.add(point)
        }
        if (order.hasCustomerLocation) {
            val point = GeoPoint(order.customerLat, order.customerLng)
            markers.add(MapMarker(point, "موقعك", MapMarkerKind.CUSTOMER))
            route.add(point)
        }
        if (markers.isNotEmpty()) {
            body.addView(sectionTitle("على الخريطة"))
            val map = DrawnMapView(this, markers, route)
            body.addView(map, fullWidth(map))
            if (order.hasCourierLocation && order.courierUpdatedAt > 0L) {
                body.addView(spacer(6))
                body.addView(
                    tv(
                        "آخر تحديث لموقع المندوب: ${formatTime(order.courierUpdatedAt)}",
                        12f, Design.MUTED
                    )
                )
            }
        }

        // بيانات السائق/المندوب عند إسناده
        if (order.hasCourier || order.driverName.isNotBlank()) {
            val courierCard = cardBox(Design.GOLD_SOFT)
            courierCard.addView(
                tv(
                    if (isSchool) "السائق" else "المندوب",
                    16f, Design.GREEN_DEEP, bold = true
                )
            )
            val driverOrCourier = order.driverName.ifBlank { order.courierName }
            if (driverOrCourier.isNotBlank()) {
                courierCard.addView(tv(driverOrCourier, 15f, Design.INK, bold = true))
            }
            if (order.courierPhone.isNotBlank()) {
                courierCard.addView(tv("الهاتف: ${order.courierPhone}", 13f, Design.MUTED))
            }
            if (order.courierArrivedAt > 0L) {
                courierCard.addView(
                    tv("وصل إليك: ${formatDate(order.courierArrivedAt)}", 13f, Design.GREEN, bold = true)
                )
            }
            body.addView(courierCard, fullWidth(courierCard, topMarginDp = 12))
        }

        // صورتا إثبات الاستلام والتسليم كما كتبهما المندوب في الطلب،
        // مع وقت كل صورة ولمس للتكبير؛ تظهر كل واحدة عند وجودها فقط
        val isSchool = section == ProtocolServiceType.SCHOOL_TRANSPORT
        val pickupProof = proofPhotoBlock(
            if (isSchool) "صورة ركوب الطالب" else "صورة إثبات الاستلام",
            order.pickupPhoto, order.pickupPhotoAt
        )
        val deliveryProof = proofPhotoBlock(
            if (isSchool) "صورة وصول الطالب" else "صورة إثبات التسليم",
            order.deliveryPhoto, order.deliveryPhotoAt
        )
        if (pickupProof != null || deliveryProof != null) {
            val proofCard = cardBox()
            proofCard.addView(tv("صور الإثبات", 16f, Design.GREEN_DEEP, bold = true))
            pickupProof?.let { proofCard.addView(it) }
            deliveryProof?.let { proofCard.addView(it) }
            body.addView(proofCard, fullWidth(proofCard, topMarginDp = 12))
        }

        // بيانات مقدم الخدمة
        if (order.providerName.isNotBlank() || order.providerPhone.isNotBlank()) {
            val providerCard = cardBox()
            providerCard.addView(tv("مقدم الخدمة", 16f, Design.GREEN_DEEP, bold = true))
            val typeLabel = if (order.providerType.isNotBlank()) {
                ProviderType.fromServer(order.providerType).label
            } else {
                ""
            }
            val nameLine = listOf(order.providerName, typeLabel)
                .filter { it.isNotBlank() }.joinToString(" • ")
            if (nameLine.isNotBlank()) {
                providerCard.addView(tv(nameLine, 15f, Design.INK, bold = true))
            }
            val place = listOf(order.providerDistrict, order.providerAddress)
                .filter { it.isNotBlank() }.joinToString(" — ")
            if (place.isNotBlank()) {
                providerCard.addView(tv(place, 13f, Design.MUTED))
            }
            if (order.providerPhone.isNotBlank()) {
                providerCard.addView(tv("الهاتف: ${order.providerPhone}", 13f, Design.MUTED))
            }
            body.addView(providerCard, fullWidth(providerCard, topMarginDp = 12))
        }

        // تفاصيل الأصناف والإجمالي
        val linesCard = cardBox()
        linesCard.addView(tv("تفاصيل الطلب", 16f, Design.GREEN_DEEP, bold = true))
        if (order.lines.isEmpty() && order.itemsText.isNotBlank()) {
            linesCard.addView(tv(order.itemsText, 14f, Design.INK))
        }
        order.lines.forEach { line ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(
                tv("${line.name} × ${line.quantity}", 14f, Design.INK),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (line.unitPrice > 0L) {
                row.addView(tv(Pricing.formatSdg(line.lineTotal), 14f, Design.MUTED))
            }
            linesCard.addView(row)
        }
        if (order.subtotal > 0L) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(4), 0, 0)
            }
            row.addView(
                tv("المجموع الفرعي", 14f, Design.MUTED),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(tv(Pricing.formatSdg(order.subtotal), 14f, Design.MUTED))
            linesCard.addView(row)
        }
        if (order.deliveryFee > 0) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(4), 0, 0)
            }
            row.addView(
                tv("رسوم التوصيل", 14f, Design.MUTED),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(tv(Pricing.formatSdg(order.deliveryFee), 14f, Design.MUTED))
            linesCard.addView(row)
        }
        val totalRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(6), 0, 0)
        }
        totalRow.addView(
            tv("الإجمالي", 15f, Design.GREEN_DEEP, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val displayTotal = when {
            order.agreementPrice > 0L -> order.agreementPrice
            order.confirmedPrice > 0L -> order.confirmedPrice + order.deliveryFee
            else -> order.total
        }
        totalRow.addView(
            tv(Pricing.formatSdg(displayTotal), 15f, Design.GREEN_DEEP, bold = true)
        )
        linesCard.addView(totalRow)
        linesCard.addView(spacer(8))
        val customerPlace = listOf(order.customerDistrict, order.address)
            .filter { it.isNotBlank() }.distinct().joinToString(" — ")
        if (customerPlace.isNotBlank()) {
            linesCard.addView(tv("عنوان التوصيل: $customerPlace", 13f, Design.MUTED))
        }
        if (order.phone.isNotBlank()) {
            linesCard.addView(tv("الهاتف: ${order.phone}", 13f, Design.MUTED))
        }
        if (order.notes.isNotBlank()) {
            linesCard.addView(tv("ملاحظات: ${order.notes}", 13f, Design.MUTED))
        }
        linesCard.addView(
            tv(
                if (order.serverId.isNotBlank()) "محفوظ في حسابك" else "محفوظ على الجهاز",
                12f, Design.GOLD_DEEP, bold = true
            )
        )
        body.addView(linesCard, fullWidth(linesCard, topMarginDp = 12))

        // الإلغاء في مرحلة الانتظار فقط
        if (order.canCancel()) {
            val cancelButton = btn("إلغاء الطلب", Design.BtnStyle.DANGER) {
                confirm("إلغاء الطلب", "متأكد من إلغاء طلبك من ${order.title}؟") {
                    val now = System.currentTimeMillis()
                    order.status = OrderStatus.CANCELLED
                    order.protocolStage = ProtocolStage.CANCELLED.serverValue
                    order.cancelledAt = now
                    order.cancelReason = "ألغاه العميل من التطبيق"
                    order.updatedAt = now
                    local.saveOrders(orders)
                    if (settings.isSignedIn && order.serverId.isNotBlank()) {
                        val serverId = order.serverId
                        runAsync({
                            FirebaseClient(settings)
                                .cancelOrder(serverId, order.cancelReason)
                            local.saveSettings(settings)
                            null
                        }) { error ->
                            if (error != null) {
                                // ربما قبله المقدم للتو؛ نزامن الحقيقة من الخادم.
                                toast("تعذر الإلغاء الآن، جارٍ تحديث حالة طلبك…")
                                refreshSingleOrder(serverId, showResult = false)
                            }
                        }
                    }
                    toast("تم إلغاء الطلب.")
                    refresh()
                }
            }
            body.addView(cancelButton, fullWidth(cancelButton, topMarginDp = 16))
        } else if (status != OrderStatus.CANCELLED &&
            status != OrderStatus.DELIVERED &&
            ServiceProtocolLogic.clientAction(order) == ClientProtocolAction.NONE &&
            ServiceProtocolLogic.effectiveStage(order) != ProtocolStage.COMPLETED
        ) {
            body.addView(spacer(10))
            body.addView(
                tv(
                    "بدأ تنفيذ طلبك، فلا يمكن إلغاؤه من التطبيق. للضرورة تواصل مع المقدم.",
                    13f, Design.MUTED
                ).apply { gravity = Gravity.CENTER }
            )
        }

        page.addView(scrollPage(body))
        return page
    }

    /**
     * بطاقة تفاصيل بروتوكول قسم الطلب: اتفاق الترحيل وفترته
     * وسائقه ورحلة اليوم، أو توفر الصيدلية وسعرها المؤكد
     * وبديلها وروشتتها، أو بديل البقالة. null إن لا تفاصيل.
     */
    private fun protocolDetailsCard(order: Order): View? {
        val section = ServiceProtocolLogic.sectionOf(order)
        val card = cardBox()
        var hasContent = false
        fun line(text: String, bold: Boolean = false, color: Int = Design.INK) {
            card.addView(tv(text, 14f, color, bold))
            hasContent = true
        }
        when (section) {
            ProtocolServiceType.SCHOOL_TRANSPORT -> {
                card.addView(
                    tv("اتفاق ترحيل المدارس", 16f, Design.GREEN_DEEP, bold = true)
                )
                if (order.studentName.isNotBlank()) line("الطالب: ${order.studentName}", true)
                if (order.schoolName.isNotBlank()) line("المدرسة: ${order.schoolName}")
                val place = listOf(order.customerDistrict, order.address)
                    .filter { it.isNotBlank() }.distinct().joinToString(" — ")
                if (place.isNotBlank()) line("الحي والعنوان: $place", color = Design.MUTED)
                AgreementType.fromServer(order.agreementType)?.let {
                    line("نوع الاتفاق: ${it.label}")
                }
                if (order.agreementPrice > 0L) {
                    line(
                        "سعر الاتفاق: ${Pricing.formatSdg(order.agreementPrice)}",
                        true, Design.GREEN_DEEP
                    )
                } else if (order.total > 0L) {
                    line(
                        "السعر التقديري: ${Pricing.formatSdg(order.total)}",
                        color = Design.MUTED
                    )
                }
                if (order.agreementStart > 0L || order.agreementEnd > 0L) {
                    val start = if (order.agreementStart > 0L) {
                        formatDate(order.agreementStart)
                    } else {
                        "—"
                    }
                    val end = if (order.agreementEnd > 0L) {
                        formatDate(order.agreementEnd)
                    } else {
                        "—"
                    }
                    line("فترة الاتفاق: من $start إلى $end")
                }
                if (order.pickupTime.isNotBlank()) {
                    line("وقت الاستلام/الذهاب: ${order.pickupTime}")
                }
                if (order.returnTime.isNotBlank()) {
                    line("وقت العودة: ${order.returnTime}")
                }
                if (order.driverName.isNotBlank()) {
                    line("السائق: ${order.driverName}", true, Design.GOLD_DEEP)
                }
                line(
                    "رحلة اليوم: ${ServiceProtocolLogic.effectiveStage(order).label}",
                    true, Design.GREEN_DEEP
                )
            }
            ProtocolServiceType.PHARMACY -> {
                card.addView(tv("طلب الصيدلية", 16f, Design.GREEN_DEEP, bold = true))
                if (order.itemsText.isNotBlank()) line("الدواء: ${order.itemsText}", true)
                if (order.availabilityNote.isNotBlank()) {
                    line("التوفر: ${order.availabilityNote}")
                }
                if (order.confirmedPrice > 0L) {
                    line(
                        "السعر المؤكد: ${Pricing.formatSdg(order.confirmedPrice)}" +
                            if (order.deliveryFee > 0L) {
                                " + توصيل ${Pricing.formatSdg(order.deliveryFee)}"
                            } else {
                                ""
                            },
                        true, Design.GREEN_DEEP
                    )
                }
                if (order.substituteNote.isNotBlank()) {
                    line("البديل المقترح: ${order.substituteNote}", true, Design.GOLD_DEEP)
                }
                proofPhotoBlock("صورة الروشتة", order.prescriptionPhoto, 0L)?.let {
                    card.addView(it)
                    hasContent = true
                }
            }
            ProtocolServiceType.GROCERY -> {
                if (order.substituteNote.isNotBlank() || order.confirmedPrice > 0L) {
                    card.addView(
                        tv("استبدال الأصناف", 16f, Design.GREEN_DEEP, bold = true)
                    )
                    if (order.substituteNote.isNotBlank()) {
                        line("البديل المقترح: ${order.substituteNote}", true, Design.GOLD_DEEP)
                    }
                    if (order.confirmedPrice > 0L) {
                        line(
                            "السعر المؤكد: ${Pricing.formatSdg(order.confirmedPrice)}",
                            true, Design.GREEN_DEEP
                        )
                    }
                    if (order.availabilityNote.isNotBlank()) {
                        line("ملاحظة التوفر: ${order.availabilityNote}", color = Design.MUTED)
                    }
                }
            }
            else -> Unit
        }
        return if (hasContent) card else null
    }

    /**
     * بطاقة قرار العميل المنتظر في بروتوكول قسمه: تأكيد اتفاق
     * الترحيل أو سعر الصيدلية أو بديل البقالة، أو رفضه بسبب
     * مكتوب فيُلغى الطلب. null إن لا قرار منتظرًا.
     */
    private fun protocolActionCard(order: Order): View? {
        val action = ServiceProtocolLogic.clientAction(order)
        if (action == ClientProtocolAction.NONE) return null
        val card = cardBox(Design.GOLD_SOFT)
        val (title, bodyText, confirmLabel) = when (action) {
            ClientProtocolAction.CONFIRM_AGREEMENT -> Triple(
                "عرض اتفاق بانتظار تأكيدك",
                "راجع سعر الاتفاق وفترته ووقت الاستلام والسائق فوق، " +
                    "ثم أكّد الاتفاق أو ارفضه بسبب.",
                "تأكيد الاتفاق"
            )
            ClientProtocolAction.CONFIRM_PRICE -> Triple(
                "السعر بانتظار تأكيدك",
                "الصيدلية أكدت التوفر والسعر" +
                    (if (order.substituteNote.isNotBlank()) " والبديل" else "") +
                    " فوق. لن يبدأ التحضير إلا بعد تأكيدك.",
                "تأكيد السعر والبدء بالتحضير"
            )
            ClientProtocolAction.APPROVE_SUBSTITUTION -> Triple(
                "بديل صنف بانتظار موافقتك",
                "البقالة عرضت بديلًا لصنف في طلبك كما هو مكتوب فوق. " +
                    "وافق عليه أو ارفضه بسبب.",
                "الموافقة على البديل"
            )
            ClientProtocolAction.NONE -> return null
        }
        card.addView(tv(title, 16f, Design.GREEN_DEEP, bold = true))
        card.addView(tv(bodyText, 13f, Design.INK))
        val confirmButton = btn(confirmLabel, Design.BtnStyle.ACCENT) {
            applyProtocolDecision(order, action, rejectReason = null)
        }
        card.addView(confirmButton, fullWidth(confirmButton, topMarginDp = 12))
        val rejectButton = btn("رفض بسبب", Design.BtnStyle.DANGER) {
            val reasonInput = input("سبب الرفض", "", singleLine = false)
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(18), dp(8), dp(18), 0)
                addView(reasonInput)
            }
            AlertDialog.Builder(this)
                .setTitle("رفض العرض")
                .setMessage("اكتب سبب الرفض، وسيُلغى الطلب ويصل السبب إلى المقدم.")
                .setView(container)
                .setPositiveButton("رفض وإلغاء الطلب") { _, _ ->
                    val reason = reasonInput.text.toString().trim()
                    if (reason.isBlank()) {
                        toast("اكتب سبب الرفض أولًا.")
                    } else {
                        applyProtocolDecision(order, action, rejectReason = reason)
                    }
                }
                .setNegativeButton("تراجع", null)
                .show()
        }
        card.addView(rejectButton, fullWidth(rejectButton, topMarginDp = 10))
        return card
    }

    /**
     * يطبّق قرار العميل محليًا فورًا ويرسله برقعة حقوله فقط
     * إن كان الطلب على الخادم؛ عند التعذر يزامن الحقيقة منه.
     */
    private fun applyProtocolDecision(
        order: Order,
        action: ClientProtocolAction,
        rejectReason: String?
    ) {
        val now = System.currentTimeMillis()
        if (rejectReason != null) {
            order.status = OrderStatus.CANCELLED
            order.protocolStage = ProtocolStage.CANCELLED.serverValue
            order.cancelledAt = now
            order.cancelReason = rejectReason
        } else {
            when (action) {
                ClientProtocolAction.CONFIRM_AGREEMENT -> {
                    order.protocolStage = ProtocolStage.AGREEMENT_ACTIVE.serverValue
                    order.status = OrderStatus.ACCEPTED
                    order.acceptedAt = now
                }
                ClientProtocolAction.CONFIRM_PRICE -> {
                    order.protocolStage = ProtocolStage.PRICE_CONFIRMED.serverValue
                    order.status = OrderStatus.ACCEPTED
                    order.acceptedAt = now
                }
                ClientProtocolAction.APPROVE_SUBSTITUTION -> {
                    order.protocolStage =
                        ProtocolStage.SUBSTITUTION_APPROVED.serverValue
                }
                ClientProtocolAction.NONE -> return
            }
        }
        order.updatedAt = now
        local.saveOrders(orders)
        if (settings.isSignedIn && order.serverId.isNotBlank()) {
            val serverId = order.serverId
            runAsync({
                val client = FirebaseClient(settings)
                if (rejectReason != null) {
                    client.rejectProtocol(serverId, rejectReason)
                } else {
                    client.confirmProtocol(serverId, action)
                }
                local.saveSettings(settings)
                null
            }) { error ->
                if (error != null) {
                    toast("تعذر إرسال قرارك الآن، جارٍ تحديث حالة طلبك…")
                    refreshSingleOrder(serverId, showResult = false)
                }
            }
        }
        toast(
            if (rejectReason != null) {
                "تم رفض العرض وإلغاء الطلب."
            } else {
                "تم تأكيد قرارك."
            }
        )
        refresh()
    }

    /**
     * يجلب طلباتي من الخادم بزر التحديث اليدوي ويطبّقها عبر
     * [applyOrders] (دمج وكشف أحداث وإشعار وإعادة رسم ببصمة).
     * التحديث التلقائي كل 3 ثوانٍ من نبضة الإبقاء حيًا صامت
     * تمامًا. لا جلب متزامن مع نبضة أو جلب آخر.
     */
    private fun refreshOrders(showResult: Boolean = true) {
        if (!settings.isSignedIn) {
            if (showResult) toast("سجّل الدخول من حسابي أولًا.")
            return
        }
        if (ordersLoading || keepAliveInFlight) {
            if (showResult) toast("جارٍ تحديث طلباتك…")
            return
        }
        ordersLoading = true
        if (showResult) toast("جارٍ تحديث طلباتك…")
        var serverOrders: List<Order>? = null
        runAsync({
            serverOrders = FirebaseClient(settings).fetchOrders()
            local.saveSettings(settings)
            null
        }) { error ->
            ordersLoading = false
            val fresh = serverOrders
            if (error == null && fresh != null) {
                applyOrders(fresh, showResult)
            } else if (showResult && error != null) {
                toast(error)
            }
        }
    }

    // ---------- حسابي ----------

    private fun accountScreen(): View {
        screenKind = "account"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(18), dp(20), dp(18), dp(22))
        }
        header.addView(tv("حسابي", 24f, Color.WHITE, bold = true))
        header.addView(
            tv(
                if (settings.isSignedIn) {
                    "مسجل الدخول: ${settings.email}"
                } else {
                    "سجّل الدخول لحفظ طلباتك وحجوزاتك في حسابك"
                },
                13f, Design.GOLD
            )
        )
        page.addView(header)

        val body = pageColumn()

        // الملف الشخصي
        body.addView(sectionTitle("بياناتي"))
        val profileCard = cardBox()
        val nameInput = input("الاسم الكامل", profile.name)
        profileCard.addView(nameInput, fullWidth(nameInput))
        val phoneInput = input("رقم الهاتف", profile.phone, InputType.TYPE_CLASS_PHONE)
        profileCard.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))
        profileCard.addView(spacer(10))
        profileCard.addView(tv("الحي", 13f, Design.MUTED, bold = true))
        val areaIndex = Catalog.areas.indexOf(profile.area).coerceAtLeast(0)
        val areaSpinner = spinner(Catalog.areas, areaIndex)
        profileCard.addView(areaSpinner, fullWidth(areaSpinner, topMarginDp = 4))
        val addressInput = input("العنوان بالتفصيل", profile.address, singleLine = false)
        profileCard.addView(addressInput, fullWidth(addressInput, topMarginDp = 10))
        val saveProfileButton = btn("حفظ بياناتي") {
            profile.name = nameInput.text.toString().trim()
            profile.phone = phoneInput.text.toString().trim()
            profile.area = Catalog.areas[areaSpinner.selectedItemPosition]
            profile.address = addressInput.text.toString().trim()
            local.saveProfile(profile)
            if (settings.isSignedIn) {
                runAsync({
                    FirebaseClient(settings).updateMemberProfile(profile)
                    local.saveSettings(settings)
                    null
                }) { /* الحفظ المحلي تم؛ المزامنة تحاول مجددًا لاحقًا */ }
            }
            toast("تم حفظ بياناتك، وستُملأ تلقائيًا في طلباتك الجاية.")
        }
        profileCard.addView(saveProfileButton, fullWidth(saveProfileButton, topMarginDp = 14))
        body.addView(profileCard, fullWidth(profileCard))

        // حسابك في خدماتنا
        body.addView(sectionTitle("حسابك في خدماتنا"))
        val accountCard = cardBox()
        if (settings.isSignedIn) {
            accountCard.addView(
                tv("أهلًا بيك، أنت مسجل الدخول", 15f, Design.GREEN, bold = true)
            )
            accountCard.addView(
                tv(
                    "طلباتك وحجوزاتك محفوظة في حسابك ${settings.email}، " +
                        "وتظهر لك من أي جهاز تسجل منه.",
                    13f, Design.MUTED
                )
            )
            val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
                signOut()
            }
            accountCard.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 12))
        } else {
            accountCard.addView(
                tv(
                    "أنشئ حسابًا أو سجّل الدخول لتحفظ طلباتك وحجوزاتك " +
                        "وتتابعها من أي جهاز.",
                    13f, Design.MUTED
                )
            )
            val emailInput = input(
                "البريد الإلكتروني", settings.email,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
            accountCard.addView(emailInput, fullWidth(emailInput, topMarginDp = 12))
            val passwordInput = input(
                "كلمة المرور (6 أحرف على الأقل)", "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
            accountCard.addView(passwordInput, fullWidth(passwordInput, topMarginDp = 10))
            val authRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val signInButton = btn("تسجيل الدخول") {
                authenticate(emailInput, passwordInput, signUp = false)
            }
            val signUpButton = btn("إنشاء حساب", Design.BtnStyle.ACCENT) {
                authenticate(emailInput, passwordInput, signUp = true)
            }
            authRow.addView(
                signInButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val signUpParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
            signUpParams.marginStart = dp(10)
            authRow.addView(signUpButton, signUpParams)
            accountCard.addView(authRow, fullWidth(authRow, topMarginDp = 12))
        }
        body.addView(accountCard, fullWidth(accountCard))

        // إشعارات الطلبات الاختيارية
        body.addView(sectionTitle("الإشعارات"))
        val notificationsCard = cardBox()
        val notificationsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        val notificationsTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, dp(12), 0)
        }
        notificationsTexts.addView(
            tv("إشعارات الطلبات", 15f, Design.INK, bold = true)
        )
        notificationsTexts.addView(
            tv(
                "تنبيه خفيف داخل التطبيق وعلى ستار الهاتف بنغمة هادئة " +
                    "عند تغير حالة طلبك أو إسناد مندوب له أو تسليمه.",
                13f, Design.MUTED
            )
        )
        notificationsRow.addView(
            notificationsTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val notificationsSwitch = Switch(this).apply {
            isChecked = notificationsEnabled
            contentDescription = "إشعارات الطلبات"
            setOnCheckedChangeListener { _, checked ->
                setNotificationsEnabled(checked)
            }
        }
        notificationsRow.addView(notificationsSwitch)
        notificationsCard.addView(notificationsRow)
        body.addView(notificationsCard, fullWidth(notificationsCard))

        // حول التطبيق وحقوق الملكية
        body.addView(sectionTitle("حول التطبيق"))
        val aboutCard = cardBox()
        val aboutRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        aboutRow.addView(iconBadge(IconType.BASKET, Design.GREEN_SOFT, Design.GREEN, 52))
        val aboutTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        aboutTexts.addView(tv("خدماتنا — تطبيق خدمات سوداني", 15f, Design.INK, bold = true))
        aboutTexts.addView(tv("الإصدار 1.2.3", 12f, Design.MUTED))
        aboutRow.addView(
            aboutTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        aboutCard.addView(aboutRow)
        aboutCard.addView(spacer(10))
        aboutCard.addView(
            tv(
                "© 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.\n" +
                    "المالك: وقاص عباس جاويش التوم\n" +
                    "البريد: wjaweesh@gmail.com\n" +
                    "الهاتف: +966545237041",
                13f, Design.MUTED
            )
        )
        body.addView(aboutCard, fullWidth(aboutCard))

        page.addView(scrollPage(body))
        return page
    }

    /** شاشة التجميد/الحذف: تمنع الطلبات والحجوزات حتى قرار الإدارة. */
    private fun frozenScreen(): View {
        screenKind = "frozen"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        page.addView(
            iconBadge(IconType.USER, Design.RED_SOFT, Design.RED, 84).apply {
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }
        )
        page.addView(spacer(18))
        page.addView(
            tv(
                if (memberDeleted) MemberLogic.DELETED_MESSAGE
                else MemberLogic.FROZEN_MESSAGE,
                18f, Design.INK, bold = true
            ).apply { gravity = Gravity.CENTER }
        )
        page.addView(spacer(10))
        page.addView(
            tv(
                "لا يمكن إتمام طلبات أو حجوزات جديدة الآن. " +
                    "طلباتك السابقة محفوظة كما هي.",
                14f, Design.MUTED
            ).apply { gravity = Gravity.CENTER }
        )
        val recheckButton = btn("تحقق مجددًا", Design.BtnStyle.SOFT) {
            checkMemberStatus(showResult = true)
        }
        page.addView(recheckButton, fullWidth(recheckButton, topMarginDp = 24))
        val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
            signOut()
        }
        page.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 10))
        return page
    }

    private fun signOut() {
        FirebaseClient(settings).signOut()
        local.saveSettings(settings)
        memberStatus = MemberStatus.UNKNOWN
        memberDeleted = false
        // الكتالوج عام للقراءة فيبقى ظاهرًا بعد الخروج أيضًا.
        providersLastSuccessAt = 0L
        // حساب جديد بعد هذا: أول جلب طلبات يبذر من جديد فلا
        // إشعارات بطلبات الحساب السابق أو القديمة.
        orderEventsBaselined = false
        knownOrderEventFingerprints = emptySet()
        loadProviders(force = true)
        toast("تم تسجيل الخروج. طلباتك على الجهاز باقية.")
        replaceRoot(Tab.ACCOUNT) { accountScreen() }
    }

    /** بوابة الطلبات والحجوزات: المجمّد والمحذوف لا يكملان. */
    private fun canPlaceOrdersOrWarn(): Boolean {
        return when {
            memberDeleted -> {
                toast(MemberLogic.DELETED_MESSAGE)
                false
            }
            !MemberLogic.canPlaceOrders(memberStatus) -> {
                toast(MemberLogic.FROZEN_MESSAGE)
                refresh()
                false
            }
            else -> true
        }
    }

    /**
     * يزامن مستند العضو ويقرأ حالته من الإدارة. تعذر الاتصال
     * لا يحبس العميل؛ تبقى آخر حالة معروفة.
     */
    private fun checkMemberStatus(showResult: Boolean = false) {
        if (!settings.isSignedIn) return
        runAsync({
            val member = FirebaseClient(settings).syncMember(
                profile, local.wasMemberRegistered(settings.uid)
            )
            if (member != null) {
                local.markMemberRegistered(settings.uid)
                memberStatus = member.status
                memberDeleted = false
            } else {
                memberDeleted = true
            }
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                if (showResult && !memberDeleted &&
                    !MemberLogic.isFrozen(memberStatus)
                ) {
                    toast("حسابك يعمل من جديد، أهلًا بيك.")
                }
                if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                    loadProviders()
                }
                refresh()
            } else if (showResult) {
                toast(error)
            }
        }
    }

    private fun authenticate(emailInput: EditText, passwordInput: EditText, signUp: Boolean) {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        when {
            !email.contains("@") || !email.contains(".") ->
                toast("اكتب بريدًا إلكترونيًا صحيحًا.")
            password.length < 6 ->
                toast("كلمة المرور 6 أحرف على الأقل.")
            else -> {
                toast(if (signUp) "جارٍ إنشاء حسابك…" else "جارٍ تسجيل الدخول…")
                runAsync({
                    val client = FirebaseClient(settings)
                    if (signUp) client.signUp(email, password) else client.signIn(email, password)
                    // إنشاء/تحديث مستند العضو وقراءة حالته من الإدارة.
                    val member = client.syncMember(
                        profile, local.wasMemberRegistered(settings.uid)
                    )
                    if (member != null) {
                        local.markMemberRegistered(settings.uid)
                        memberStatus = member.status
                        memberDeleted = false
                    } else {
                        memberDeleted = true
                    }
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        // أول جلب طلبات لهذا الحساب يبذر الحالات
                        // القديمة فلا إشعار بها؛ النبضة تجلبه خلال
                        // 3 ثوانٍ.
                        orderEventsBaselined = false
                        knownOrderEventFingerprints = emptySet()
                        if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                            toast("أهلًا بيك، تم تسجيل الدخول.")
                            loadProviders(force = true)
                        }
                        refresh()
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }

}
