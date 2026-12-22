package com.waqas.sudanservices.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * قسم الخدمة كما يُكتب في حقل `serviceType` داخل مستند الطلب
 * الموحد `orders`. القيم حرفية ومتفق عليها بين التطبيقات:
 * restaurant/grocery/pharmacy/school_transport/other.
 */
enum class ProtocolServiceType(val serverValue: String, val label: String) {
    RESTAURANT("restaurant", "مطاعم"),
    GROCERY("grocery", "بقالة ومقاضي"),
    PHARMACY("pharmacy", "صيدلية"),
    SCHOOL_TRANSPORT("school_transport", "ترحيل مدارس"),
    OTHER("other", "خدمات أخرى");

    companion object {
        /** null عند غياب الحقل أو قيمة غير معروفة (طلبات قديمة). */
        fun fromServer(value: String?): ProtocolServiceType? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/**
 * مرحلة البروتوكول الخاص بكل خدمة كما تُكتب في `protocolStage`.
 * كل قسم يعرض مراحله وحده؛ انظر [ServiceProtocolLogic.stagesFor].
 */
enum class ProtocolStage(val serverValue: String, val label: String) {
    REQUESTED("requested", "بانتظار المقدم"),
    AGREEMENT_OFFERED("agreement_offered", "عرض اتفاق بانتظار تأكيدك"),
    AGREEMENT_ACTIVE("agreement_active", "الاتفاق مؤكد وساري"),
    TRIP_READY("trip_ready", "رحلة اليوم جاهزة"),
    TRIP_PICKED_UP("trip_picked_up", "ركب الطالب في الترحيل"),
    TRIP_DELIVERED("trip_delivered", "وصل الطالب إلى المدرسة"),
    RETURNING("returning", "الترحيل في طريق العودة"),
    COMPLETED("completed", "اكتملت رحلة اليوم"),
    CANCELLED("cancelled", "ملغي"),
    AVAILABILITY_CHECK("availability_check", "جارٍ التأكد من توفر الدواء"),
    PRICE_CONFIRMED("price_confirmed", "أكدت السعر وبانتظار التحضير"),
    SUBSTITUTION_OFFERED("substitution_offered", "عرض بديل بانتظار موافقتك"),
    SUBSTITUTION_APPROVED("substitution_approved", "وافقت على البديل"),
    PREPARING("preparing", "قيد التحضير"),
    READY("ready", "جاهز للاستلام"),
    PICKED_UP("picked_up", "استلمه المندوب"),
    ON_THE_WAY("on_the_way", "في الطريق إليك"),
    DELIVERED("delivered", "تم التسليم");

    companion object {
        /** null عند غياب الحقل أو قيمة غير معروفة (طلبات قديمة). */
        fun fromServer(value: String?): ProtocolStage? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/** نوع اتفاق ترحيل المدارس كما يُكتب في `agreementType`. */
enum class AgreementType(val serverValue: String, val label: String) {
    DAILY("daily", "يومي"),
    WEEKLY("weekly", "أسبوعي"),
    MONTHLY("monthly", "شهري");

    companion object {
        fun fromServer(value: String?): AgreementType? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/** قرار ينتظره البروتوكول من العميل الآن، أو لا شيء. */
enum class ClientProtocolAction {
    NONE,

    /** تأكيد عرض اتفاق ترحيل المدارس أو رفضه بسبب. */
    CONFIRM_AGREEMENT,

    /** تأكيد سعر/بديل الصيدلية قبل التحضير أو رفضه بسبب. */
    CONFIRM_PRICE,

    /** الموافقة على استبدال صنف بقالة أو رفضه بسبب. */
    APPROVE_SUBSTITUTION
}

/** مرحلة واحدة في خط تتبع قسم الخدمة كما تُعرض للعميل. */
data class ProtocolStageItem(
    val stage: ProtocolStage,
    val label: String,
    val reached: Boolean,
    val current: Boolean
)

/**
 * منطق نقي لأقسام الخدمات وبروتوكول كل قسم، بلا اعتماد على
 * أندرويد فقابل لاختبارات الوحدة. الحقول الجديدة اختيارية:
 * الطلب القديم يقرأها فارغة/صفرًا، والقسم والمرحلة يُستنتجان
 * عند العرض من `providerType`/`type`/`status` حتى يبقى الطلب
 * القديم في قسمه الصحيح بمرحلة مفهومة.
 */
object ServiceProtocolLogic {

    /** حد صورة الروشتة بعد الضغط: 300KB بايتات JPEG قبل Base64. */
    const val MAX_PRESCRIPTION_BYTES = 300 * 1024

    /** الأقسام الأربعة الرئيسة بترتيب عرضها، و«أخرى» للقديم/السريع. */
    val mainSections: List<ProtocolServiceType> = listOf(
        ProtocolServiceType.RESTAURANT,
        ProtocolServiceType.GROCERY,
        ProtocolServiceType.PHARMACY,
        ProtocolServiceType.SCHOOL_TRANSPORT
    )

    /** قسم الطلب: من serviceType، وإلا من نوع المقدم، وإلا من نوع الطلب. */
    fun sectionOf(order: Order): ProtocolServiceType =
        ProtocolServiceType.fromServer(order.serviceType)
            ?: ProtocolServiceType.fromServer(order.providerType)
            ?: when (order.type) {
                ServiceType.RESTAURANT -> ProtocolServiceType.RESTAURANT
                ServiceType.GROCERY -> ProtocolServiceType.GROCERY
                ServiceType.PHARMACY -> ProtocolServiceType.PHARMACY
                ServiceType.SCHOOL_TRANSPORT -> ProtocolServiceType.SCHOOL_TRANSPORT
                else -> ProtocolServiceType.OTHER
            }

    /** قسم مقدم خدمة حقيقي من نوعه على الخادم. */
    fun sectionOf(provider: Provider): ProtocolServiceType =
        ProtocolServiceType.fromServer(provider.type.serverValue)
            ?: ProtocolServiceType.OTHER

    /** طلبات قسم واحد فقط، بترتيبها كما هي (الأحدث أولًا عادة). */
    fun ordersInSection(
        orders: List<Order>,
        section: ProtocolServiceType
    ): List<Order> = orders.filter { sectionOf(it) == section }

    /** مقدمو قسم واحد فقط. */
    fun providersInSection(
        providers: List<Provider>,
        section: ProtocolServiceType
    ): List<Provider> = providers.filter { sectionOf(it) == section }

    /** أول مرحلة يكتبها العميل عند إنشاء طلب القسم. */
    fun initialStage(section: ProtocolServiceType): ProtocolStage =
        if (section == ProtocolServiceType.PHARMACY) {
            ProtocolStage.AVAILABILITY_CHECK
        } else {
            ProtocolStage.REQUESTED
        }

    /**
     * مرحلة الطلب الفعلية المعروضة: protocolStage إن وُجدت،
     * والإلغاء من status يغلب دائمًا، والطلب القديم بلا مرحلة
     * تُستنتج مرحلته من حالته الموحدة.
     */
    fun effectiveStage(order: Order): ProtocolStage {
        if (order.effectiveStatus() == OrderStatus.CANCELLED) {
            return ProtocolStage.CANCELLED
        }
        ProtocolStage.fromServer(order.protocolStage)?.let { return it }
        val section = sectionOf(order)
        return when (order.effectiveStatus()) {
            OrderStatus.PENDING -> initialStage(section)
            OrderStatus.ACCEPTED -> when (section) {
                ProtocolServiceType.SCHOOL_TRANSPORT -> ProtocolStage.AGREEMENT_ACTIVE
                ProtocolServiceType.PHARMACY -> ProtocolStage.PRICE_CONFIRMED
                else -> ProtocolStage.PREPARING
            }
            OrderStatus.PREPARING -> ProtocolStage.PREPARING
            OrderStatus.READY -> ProtocolStage.READY
            OrderStatus.PICKED_UP -> ProtocolStage.PICKED_UP
            OrderStatus.ON_THE_WAY -> ProtocolStage.ON_THE_WAY
            OrderStatus.DELIVERED ->
                if (section == ProtocolServiceType.SCHOOL_TRANSPORT) {
                    ProtocolStage.COMPLETED
                } else {
                    ProtocolStage.DELIVERED
                }
            OrderStatus.CANCELLED -> ProtocolStage.CANCELLED
        }
    }

    /**
     * خط مراحل قسم الطلب وحده: الترحيل باتفاقه ورحلة اليوم،
     * والصيدلية بفحص التوفر وتأكيد السعر، والبقالة يظهر فيها
     * الاستبدال عند عرضه فقط، والمطعم بمراحل التحضير والتوصيل.
     * الملغي لا خط له.
     */
    fun stagesFor(order: Order): List<ProtocolStageItem> {
        val current = effectiveStage(order)
        if (current == ProtocolStage.CANCELLED) return emptyList()
        val stages = when (sectionOf(order)) {
            ProtocolServiceType.SCHOOL_TRANSPORT -> listOf(
                ProtocolStage.REQUESTED,
                ProtocolStage.AGREEMENT_OFFERED,
                ProtocolStage.AGREEMENT_ACTIVE,
                ProtocolStage.TRIP_READY,
                ProtocolStage.TRIP_PICKED_UP,
                ProtocolStage.TRIP_DELIVERED,
                ProtocolStage.RETURNING,
                ProtocolStage.COMPLETED
            )
            ProtocolServiceType.PHARMACY -> buildList {
                add(ProtocolStage.AVAILABILITY_CHECK)
                if (current == ProtocolStage.SUBSTITUTION_OFFERED ||
                    order.substituteNote.isNotBlank()
                ) {
                    add(ProtocolStage.SUBSTITUTION_OFFERED)
                }
                add(ProtocolStage.PRICE_CONFIRMED)
                add(ProtocolStage.PREPARING)
                add(ProtocolStage.READY)
                add(ProtocolStage.PICKED_UP)
                add(ProtocolStage.ON_THE_WAY)
                add(ProtocolStage.DELIVERED)
            }
            ProtocolServiceType.GROCERY -> buildList {
                add(ProtocolStage.REQUESTED)
                if (current == ProtocolStage.SUBSTITUTION_OFFERED ||
                    current == ProtocolStage.SUBSTITUTION_APPROVED ||
                    order.substituteNote.isNotBlank()
                ) {
                    add(ProtocolStage.SUBSTITUTION_OFFERED)
                    add(ProtocolStage.SUBSTITUTION_APPROVED)
                }
                add(ProtocolStage.PREPARING)
                add(ProtocolStage.READY)
                add(ProtocolStage.PICKED_UP)
                add(ProtocolStage.ON_THE_WAY)
                add(ProtocolStage.DELIVERED)
            }
            else -> listOf(
                ProtocolStage.REQUESTED,
                ProtocolStage.PREPARING,
                ProtocolStage.READY,
                ProtocolStage.PICKED_UP,
                ProtocolStage.ON_THE_WAY,
                ProtocolStage.DELIVERED
            )
        }
        val currentIndex = stages.indexOf(current)
        return stages.mapIndexed { index, stage ->
            ProtocolStageItem(
                stage = stage,
                label = stage.label,
                reached = currentIndex >= 0 && index <= currentIndex,
                current = stage == current
            )
        }
    }

    /**
     * القرار المنتظر من العميل الآن بحسب قسمه ومرحلته فقط:
     * اتفاق معروض، أو سعر صيدلية مؤكد التوفر (مرحلة فحص
     * التوفر مع confirmedPrice موجب، أو بديل معروض)، أو
     * استبدال صنف بقالة معروض. غير ذلك لا قرار.
     */
    fun clientAction(order: Order): ClientProtocolAction {
        val stage = effectiveStage(order)
        return when (sectionOf(order)) {
            ProtocolServiceType.SCHOOL_TRANSPORT ->
                if (stage == ProtocolStage.AGREEMENT_OFFERED) {
                    ClientProtocolAction.CONFIRM_AGREEMENT
                } else {
                    ClientProtocolAction.NONE
                }
            ProtocolServiceType.PHARMACY ->
                if (stage == ProtocolStage.SUBSTITUTION_OFFERED ||
                    (stage == ProtocolStage.AVAILABILITY_CHECK &&
                        order.confirmedPrice > 0L)
                ) {
                    ClientProtocolAction.CONFIRM_PRICE
                } else {
                    ClientProtocolAction.NONE
                }
            ProtocolServiceType.GROCERY ->
                if (stage == ProtocolStage.SUBSTITUTION_OFFERED) {
                    ClientProtocolAction.APPROVE_SUBSTITUTION
                } else {
                    ClientProtocolAction.NONE
                }
            else -> ClientProtocolAction.NONE
        }
    }

    /** هل صورة الروشتة (Base64) ضمن حد 300KB بعد فك ترميزها؟ الفارغة ضمنه. */
    fun prescriptionWithinLimit(base64: String): Boolean {
        val cleaned = base64.trim()
            .substringAfter("base64,", base64.trim())
            .replace(Regex("\\s"), "")
        if (cleaned.isEmpty()) return true
        val padding = cleaned.takeLastWhile { it == '=' }.length
        val decodedBytes = cleaned.length / 4 * 3 - padding
        return decodedBytes in 1..MAX_PRESCRIPTION_BYTES
    }
}
