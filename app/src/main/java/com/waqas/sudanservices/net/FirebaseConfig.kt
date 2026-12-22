package com.waqas.sudanservices.net

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * إعدادات خادم Firebase (خدمة قوقل) المدمجة في التطبيق مباشرة،
 * حتى يعمل جاهزًا دون أن يدخل العميل أي شيء.
 *
 * تُعبَّأ القيمتان التاليتان من مشروع Firebase الخاص بوقاص قبل البناء:
 * - PROJECT_ID: معرّف المشروع كما يظهر في Firebase Console.
 * - WEB_API_KEY: مفتاح الويب العام للعميل (ليس سرًا؛ يُدمج عادة
 *   في تطبيقات Firebase، والحماية الحقيقية بقواعد أمان Firestore).
 *
 * إن بقيتا فارغتين يعمل التطبيق بالوضع التجريبي المحلي الكامل
 * وتظهر شارة «الوضع التجريبي». ويمكن تجاوز القيمتين من
 * «الإعدادات المتقدمة» في شاشة حسابي عند الحاجة.
 */
object FirebaseConfig {
    const val PROJECT_ID: String = "khadamatna-sudan"
    const val WEB_API_KEY: String = "AIzaSyAou_Ywk_wf7dXKtJVBLxTaVPehfnyZP2M"

    val isEmbedded: Boolean
        get() = PROJECT_ID.isNotBlank() && WEB_API_KEY.isNotBlank()
}
