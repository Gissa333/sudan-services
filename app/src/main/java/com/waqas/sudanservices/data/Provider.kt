package com.waqas.sudanservices.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * نوع مقدم الخدمة كما يكتبه تطبيق مقدم الخدمة على الخادم،
 * مع اسمه العربي ونوع الخدمة المقابل في واجهة العميل.
 */
enum class ProviderType(
    val serverValue: String,
    val label: String,
    val serviceType: ServiceType
) {
    RESTAURANT("restaurant", "مطعم", ServiceType.RESTAURANT),
    GROCERY("grocery", "بقالة وسوبرماركت", ServiceType.GROCERY),
    PHARMACY("pharmacy", "صيدلية", ServiceType.PHARMACY),
    SCHOOL_TRANSPORT("school_transport", "ترحيل مدارس", ServiceType.SCHOOL_TRANSPORT),
    OTHER("other", "خدمة أخرى", ServiceType.OTHER);

    companion object {
        fun fromServer(value: String?): ProviderType =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() } ?: OTHER
    }
}

/**
 * مقدم خدمة حقيقي: مستند providers/{providerUid} كما يضيفه
 * صاحبه من تطبيق مقدم الخدمة. الأسعار Long والأزمنة millis
 * والإحداثيات Double، بالنموذج الموحد حرفيًا.
 */
data class Provider(
    /** معرّف مستند المقدم، وهو معرّف حساب صاحبه نفسه. */
    val id: String,
    val ownerId: String,
    val name: String,
    val type: ProviderType,
    val description: String = "",
    val district: String = "",
    val address: String = "",
    val phone: String = "",
    val deliveryFee: Long = 0L,
    val minOrder: Long = 0L,
    val open: Boolean = true,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val location: GeoPoint get() = GeoPoint(lat, lng)
    val hasLocation: Boolean get() = location.isValid

    /**
     * واجهة المقدم كمتجر في شاشات العميل الحالية، بأصنافه المتاحة
     * فقط، حتى تعمل السلة وإتمام الطلب كما هما. رسوم التوصيل
     * والحد الأدنى كما حددهما المقدم نفسه.
     */
    fun toStore(products: List<ProviderProduct>): Store = Store(
        id = "provider:$id",
        name = name,
        type = type.serviceType,
        area = district,
        rating = 0.0,
        deliveryMinutes = 0,
        deliveryFee = deliveryFee,
        minOrder = minOrder,
        tagline = description,
        products = products
            .filter { it.providerId == id && it.available }
            .sortedWith(compareBy({ it.category }, { it.name }))
            .map { it.toProduct() },
        provider = this
    )
}

/** صنف عند مقدم خدمة: مستند products/{autoId} بالنموذج الموحد. */
data class ProviderProduct(
    val id: String,
    val providerId: String,
    val providerName: String = "",
    val providerType: String = "",
    val category: String = "",
    val name: String,
    val description: String = "",
    val price: Long = 0L,
    val available: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun toProduct(): Product = Product(
        id = id,
        name = name,
        unit = "",
        price = price,
        category = category.ifBlank { "أصناف" },
        description = description
    )
}

/**
 * قرار إعادة تحميل كتالوج المقدمين: لا تحميلان متزامنان أبدًا،
 * وأول مرة دائمًا. التحميل القسري [force] (نبضة الإبقاء حيًا كل
 * 3 ثوانٍ أثناء الواجهة، أو عودة للتطبيق) يتجاوز حد الفاصل حتى
 * لا يخنق النبضةَ حدٌّ أطول منها؛ أما دخول الشاشات العادي فيُخنق
 * بحد 10 ثوانٍ من آخر نجاح حتى لا تتكرر الجلبات عند تقارب
 * المحفزات. الفشل لا يحدّث وقت آخر نجاح فتتاح المحاولة التالية.
 */
object CatalogRefreshLogic {
    const val MIN_INTERVAL_MILLIS = 10_000L

    fun shouldLoad(
        nowMillis: Long,
        lastSuccessAtMillis: Long,
        force: Boolean,
        inFlight: Boolean
    ): Boolean {
        if (inFlight) return false
        if (force) return true
        if (lastSuccessAtMillis <= 0L) return true
        return nowMillis - lastSuccessAtMillis >= MIN_INTERVAL_MILLIS
    }

    /**
     * بصمة الكتالوج المعروض: كل حقول المقدمين والأصناف التي
     * تظهر للعميل أو تؤثر في الطلب، مرتبة بالمعرّف حتى لا يغيّر
     * اختلاف ترتيب الخادم البصمة. طوابع الإنشاء والتحديث خارجها
     * فلا تُعاد رسم الشاشة (ولا ينقطع التمرير) إن لم يتغير
     * المعروض فعليًا.
     */
    fun fingerprint(
        providers: List<Provider>,
        products: List<ProviderProduct>
    ): Int {
        var hash = 17
        for (provider in providers.sortedBy { it.id }) {
            hash = 31 * hash + provider.id.hashCode()
            hash = 31 * hash + provider.ownerId.hashCode()
            hash = 31 * hash + provider.name.hashCode()
            hash = 31 * hash + provider.type.hashCode()
            hash = 31 * hash + provider.description.hashCode()
            hash = 31 * hash + provider.district.hashCode()
            hash = 31 * hash + provider.address.hashCode()
            hash = 31 * hash + provider.phone.hashCode()
            hash = 31 * hash + provider.deliveryFee.hashCode()
            hash = 31 * hash + provider.minOrder.hashCode()
            hash = 31 * hash + provider.open.hashCode()
            hash = 31 * hash + provider.lat.hashCode()
            hash = 31 * hash + provider.lng.hashCode()
        }
        hash = 31 * hash + products.size
        for (product in products.sortedBy { it.id }) {
            hash = 31 * hash + product.id.hashCode()
            hash = 31 * hash + product.providerId.hashCode()
            hash = 31 * hash + product.providerName.hashCode()
            hash = 31 * hash + product.providerType.hashCode()
            hash = 31 * hash + product.category.hashCode()
            hash = 31 * hash + product.name.hashCode()
            hash = 31 * hash + product.description.hashCode()
            hash = 31 * hash + product.price.hashCode()
            hash = 31 * hash + product.available.hashCode()
        }
        return hash
    }
}
