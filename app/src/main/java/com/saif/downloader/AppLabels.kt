package com.saif.downloader

internal val appLanguages = listOf("System", "en", "hi", "ur", "bn", "es", "ar")

// UI copy only. Never translate stored routes, filenames, addresses or page content.
internal fun appLabels(language: String): Map<String, String> {
    val column = appLanguages.indexOf(language) - 1
    if (column <= 0) return emptyMap()
    return translations.lineSequence().filter { it.isNotBlank() }.associate {
        val row = it.split('|')
        row.first() to row[column]
    }
}

// English | Hindi | Urdu | Bengali | Spanish | Arabic
private const val translations = """
Settings|सेटिंग्स|ترتیبات|সেটিংস|Ajustes|الإعدادات
Language|भाषा|زبان|ভাষা|Idioma|اللغة
App language|ऐप की भाषा|ایپ کی زبان|অ্যাপের ভাষা|Idioma de la aplicación|لغة التطبيق
Preferred website language|वेबसाइट की पसंदीदा भाषा|ویب سائٹ کی ترجیحی زبان|ওয়েবসাইটের পছন্দের ভাষা|Idioma preferido de los sitios|لغة المواقع المفضلة
Search languages|भाषा खोजें|زبان تلاش کریں|ভাষা খুঁজুন|Buscar idiomas|البحث عن لغة
Show more languages|और भाषाएँ दिखाएँ|مزید زبانیں دکھائیں|আরও ভাষা দেখুন|Mostrar más idiomas|عرض المزيد من اللغات
General|सामान्य|عمومی|সাধারণ|General|عام
Search|खोजें|تلاش|খুঁজুন|Buscar|بحث
Tabs|टैब|ٹیبز|ট্যাব|Pestañas|علامات التبويب
Homepage|होमपेज|ہوم پیج|হোমপেজ|Página de inicio|الصفحة الرئيسية
Customize|रूप बदलें|حسب ضرورت بنائیں|কাস্টমাইজ করুন|Personalizar|تخصيص
Passwords|पासवर्ड|پاس ورڈز|পাসওয়ার্ড|Contraseñas|كلمات المرور
Autofill|अपने आप भरें|خودکار اندراج|স্বয়ংক্রিয় পূরণ|Autorrelleno|الملء التلقائي
Accessibility|सुलभता|رسائی|সহায়ক সুবিধা|Accesibilidad|تسهيل الاستخدام
Translations|अनुवाद|ترجمے|অনুবাদ|Traducciones|الترجمات
Page summaries|पेज के सारांश|صفحات کے خلاصے|পাতার সারাংশ|Resúmenes de páginas|ملخصات الصفحات
AI controls|AI नियंत्रण|AI کنٹرولز|AI নিয়ন্ত্রণ|Controles de IA|عناصر تحكم الذكاء الاصطناعي
Set as default browser|डिफ़ॉल्ट ब्राउज़र बनाएँ|ڈیفالٹ براؤزر بنائیں|ডিফল্ট ব্রাউজার করুন|Usar como navegador predeterminado|تعيين كمتصفح افتراضي
Privacy and security|निजता और सुरक्षा|رازداری اور سلامتی|গোপনীয়তা ও নিরাপত্তা|Privacidad y seguridad|الخصوصية والأمان
Private browsing|निजी ब्राउज़िंग|نجی براؤزنگ|ব্যক্তিগত ব্রাউজিং|Navegación privada|التصفح الخاص
HTTPS-Only Mode|सिर्फ़ HTTPS मोड|صرف HTTPS موڈ|শুধু HTTPS মোড|Solo HTTPS|وضع HTTPS فقط
DNS over HTTPS|HTTPS पर DNS|HTTPS پر DNS|HTTPS দিয়ে DNS|DNS sobre HTTPS|DNS عبر HTTPS
Ad blocking|विज्ञापन रोकें|اشتہارات روکیں|বিজ্ঞাপন আটকান|Bloqueo de anuncios|حظر الإعلانات
Enhanced Tracking Protection|बेहतर ट्रैकिंग सुरक्षा|ٹریکنگ سے بہتر تحفظ|উন্নত ট্র্যাকিং সুরক্ষা|Protección antirrastreo mejorada|الحماية المحسنة من التعقب
Site settings|साइट सेटिंग्स|سائٹ کی ترتیبات|সাইট সেটিংস|Ajustes de sitios|إعدادات المواقع
Cache|कैश|کیش|ক্যাশ|Caché|ذاكرة التخزين المؤقت
Delete browsing data|ब्राउज़िंग डेटा मिटाएँ|براؤزنگ ڈیٹا مٹائیں|ব্রাউজিং ডেটা মুছুন|Borrar datos de navegación|حذف بيانات التصفح
Delete browsing data on quit|बंद करते समय डेटा मिटाएँ|بند کرتے وقت ڈیٹا مٹائیں|বন্ধ করলে ডেটা মুছুন|Borrar datos al salir|حذف البيانات عند الخروج
Notifications|सूचनाएँ|اطلاعات|বিজ্ঞপ্তি|Notificaciones|الإشعارات
Data collection|डेटा संग्रह|ڈیٹا جمع کرنا|ডেটা সংগ্রহ|Recopilación de datos|جمع البيانات
Advanced|उन्नत|اعلیٰ|উন্নত|Avanzado|متقدم
Extensions|एक्सटेंशन|ایکسٹینشنز|এক্সটেনশন|Extensiones|الإضافات
Open links in apps|ऐप में लिंक खोलें|ایپس میں لنکس کھولیں|অ্যাপে লিঙ্ক খুলুন|Abrir enlaces en aplicaciones|فتح الروابط في التطبيقات
Download Settings|डाउनलोड सेटिंग्स|ڈاؤن لوڈ کی ترتیبات|ডাউনলোড সেটিংস|Ajustes de descarga|إعدادات التنزيل
Backup and restore|बैकअप और बहाली|بیک اپ اور بحالی|ব্যাকআপ ও পুনরুদ্ধার|Copia de seguridad y restauración|النسخ الاحتياطي والاستعادة
Browser engine|ब्राउज़र इंजन|براؤزر انجن|ব্রাউজার ইঞ্জিন|Motor del navegador|محرك المتصفح
Browser Labs|प्रयोगात्मक सुविधाएँ|تجرباتی خصوصیات|পরীক্ষামূলক সুবিধা|Funciones experimentales|ميزات تجريبية
Remote updates|रिमोट अपडेट|ریموٹ اپ ڈیٹس|রিমোট আপডেট|Actualizaciones remotas|تحديثات عن بعد
Remote debugging via USB|USB से रिमोट डीबगिंग|USB سے ریموٹ ڈیبگنگ|USB দিয়ে দূরবর্তী ডিবাগিং|Depuración remota por USB|تصحيح الأخطاء عبر USB
Local network access|स्थानीय नेटवर्क की पहुँच|مقامی نیٹ ورک تک رسائی|স্থানীয় নেটওয়ার্কের অনুমতি|Acceso a la red local|الوصول إلى الشبكة المحلية
About|परिचय|تعارف|পরিচিতি|Información|حول
Feedback|सुझाव|رائے|মতামত|Comentarios|ملاحظات
About Velox|Velox के बारे में|Velox کے بارے میں|Velox সম্পর্কে|Acerca de Velox|حول Velox
Move data between devices|दूसरे डिवाइस पर डेटा भेजें|آلات کے درمیان ڈیٹا منتقل کریں|ডিভাইসে ডেটা সরান|Transferir datos entre dispositivos|نقل البيانات بين الأجهزة
Back up bookmarks and shortcuts, including regular tabs as bookmarks|बुकमार्क और शॉर्टकट का बैकअप लें, सामान्य टैब भी बुकमार्क के रूप में सहेजें|بک مارکس اور شارٹ کٹس کا بیک اپ لیں، عام ٹیب بھی بک مارک بنائیں|বুকমার্ক ও শর্টকাট ব্যাকআপ করুন, সাধারণ ট্যাব বুকমার্ক হিসেবে রাখুন|Guardar marcadores y accesos directos, incluidas las pestañas normales como marcadores|نسخ الإشارات والاختصارات وحفظ علامات التبويب العادية كإشارات
Search settings|सेटिंग्स खोजें|ترتیبات تلاش کریں|সেটিংস খুঁজুন|Buscar ajustes|البحث في الإعدادات
No settings found|कोई सेटिंग नहीं मिली|کوئی ترتیب نہیں ملی|কোনো সেটিং পাওয়া যায়নি|Sin resultados|لا توجد إعدادات
System|सिस्टम|سسٹم|সিস্টেম|Sistema|النظام
Light|हल्का|روشن|হালকা|Claro|فاتح
Dark|गहरा|گہرا|গাঢ়|Oscuro|داكن
On|चालू|چالو|চালু|Sí|مفعّل
Off|बंद|بند|বন্ধ|No|متوقف
Back|पीछे|پیچھے|পিছনে|Atrás|رجوع
Forward|आगे|آگے|সামনে|Adelante|التالي
Share|शेयर करें|شیئر کریں|শেয়ার|Compartir|مشاركة
Refresh|रीफ़्रेश|تازہ کریں|রিফ্রেশ|Recargar|تحديث
History|इतिहास|سرگزشت|ইতিহাস|Historial|السجل
Bookmarks|बुकमार्क|بک مارکس|বুকমার্ক|Marcadores|الإشارات
Downloads|डाउनलोड|ڈاؤن لوڈز|ডাউনলোড|Descargas|التنزيلات
Files|फ़ाइलें|فائلیں|ফাইল|Archivos|الملفات
More|और विकल्प|مزید|আরও|Más|المزيد
Ad Blocker|विज्ञापन रोकें|اشتہار روکیں|বিজ্ঞাপন রোধ|Bloqueador|مانع الإعلانات
Night mode|नाइट मोड|نائٹ موڈ|নাইট মোড|Modo noche|الوضع الليلي
Make Velox your default|Velox को डिफ़ॉल्ट बनाएँ|Velox کو ڈیفالٹ بنائیں|Velox ডিফল্ট করুন|Usar Velox por defecto|اجعل Velox المتصفح الافتراضي
Open links in Velox|Velox में लिंक खोलें|Velox میں لنکس کھولیں|Velox এ লিঙ্ক খুলুন|Abrir enlaces en Velox|فتح الروابط في Velox
Customize homepage|होमपेज बदलें|ہوم پیج بدلیں|হোমপেজ সাজান|Personalizar inicio|تخصيص الصفحة الرئيسية
Bookmark page|पेज बुकमार्क करें|صفحہ بک مارک کریں|বুকমার্ক করুন|Marcar página|إضافة إشارة
Find in page|पेज में खोजें|صفحے میں تلاش کریں|পাতায় খুঁজুন|Buscar en la página|البحث في الصفحة
Desktop site|डेस्कटॉप साइट|ڈیسک ٹاپ سائٹ|ডেস্কটপ সাইট|Sitio de escritorio|موقع سطح المكتب
New tab|नया टैब|نیا ٹیب|নতুন ট্যাব|Nueva pestaña|علامة تبويب جديدة
Private tab|निजी टैब|نجی ٹیب|ব্যক্তিগত ট্যাব|Pestaña privada|علامة تبويب خاصة
Home|होम|ہوم|হোম|Inicio|الرئيسية
Go|जाएँ|جائیں|যান|Ir|انتقال
Next|अगला|اگلا|পরবর্তী|Siguiente|التالي
Close|बंद करें|بند کریں|বন্ধ করুন|Cerrar|إغلاق
Cancel|रद्द करें|منسوخ کریں|বাতিল|Cancelar|إلغاء
Apply|लागू करें|لاگو کریں|প্রয়োগ করুন|Aplicar|تطبيق
Save|सहेजें|محفوظ کریں|সংরক্ষণ|Guardar|حفظ
Add|जोड़ें|شامل کریں|যোগ করুন|Añadir|إضافة
Remove|हटाएँ|ہٹائیں|সরান|Quitar|إزالة
Delete|मिटाएँ|مٹائیں|মুছুন|Eliminar|حذف
Open|खोलें|کھولیں|খুলুন|Abrir|فتح
Copy|कॉपी करें|کاپی کریں|কপি করুন|Copiar|نسخ
Search tabs|टैब खोजें|ٹیب تلاش کریں|ট্যাব খুঁজুন|Buscar pestañas|البحث في التبويبات
Tab settings|टैब सेटिंग्स|ٹیب کی ترتیبات|ট্যাব সেটিংস|Ajustes de pestañas|إعدادات التبويبات
Tab closed|टैब बंद हुआ|ٹیب بند ہوا|ট্যাব বন্ধ হয়েছে|Pestaña cerrada|أُغلقت علامة التبويب
UNDO|वापस लाएँ|واپس لائیں|ফিরিয়ে আনুন|Deshacer|تراجع
This time search in|इस बार यहाँ खोजें|اس بار یہاں تلاش کریں|এবার এখানে খুঁজুন|Buscar esta vez en|ابحث هذه المرة في
Search %s or type URL|%s में खोजें या URL लिखें|%s پر تلاش کریں یا URL لکھیں|%s এ খুঁজুন বা URL লিখুন|Buscar en %s o escribir URL|البحث في %s أو كتابة رابط
Add shortcut|शॉर्टकट जोड़ें|شارٹ کٹ بنائیں|শর্টকাট যোগ করুন|Añadir acceso directo|إضافة اختصار
Remove shortcut?|शॉर्टकट हटाएँ?|شارٹ کٹ ہٹائیں؟|শর্টকাট সরাবেন?|¿Quitar acceso directo?|إزالة الاختصار؟
Website URL|वेबसाइट का पता|ویب سائٹ کا پتہ|ওয়েবসাইটের ঠিকানা|URL del sitio|عنوان الموقع
Continue browsing|ब्राउज़िंग जारी रखें|براؤزنگ جاری رکھیں|ব্রাউজিং চালিয়ে যান|Seguir navegando|متابعة التصفح
Wallpapers|वॉलपेपर|وال پیپرز|ওয়ালপেপার|Fondos de pantalla|الخلفيات
Live wallpapers|लाइव वॉलपेपर|متحرک وال پیپر|লাইভ ওয়ালপেপার|Fondos animados|خلفيات متحركة
Day wallpaper|दिन का वॉलपेपर|دن کا وال پیپر|দিনের ওয়ালপেপার|Fondo diurno|خلفية النهار
Night wallpaper|रात का वॉलपेपर|رات کا وال پیپر|রাতের ওয়ালপেপার|Fondo nocturno|خلفية الليل
Choose photo or video|फ़ोटो या वीडियो चुनें|تصویر یا ویڈیو چنیں|ছবি বা ভিডিও বাছুন|Elegir foto o vídeo|اختر صورة أو فيديو
Classic wallpapers|क्लासिक वॉलपेपर|کلاسک وال پیپر|ক্লাসিক ওয়ালপেপার|Fondos clásicos|خلفيات كلاسيكية
Hide classic wallpapers|क्लासिक वॉलपेपर छिपाएँ|کلاسک وال پیپر چھپائیں|ক্লাসিক ওয়ালপেপার লুকান|Ocultar fondos clásicos|إخفاء الخلفيات الكلاسيكية
Opening screen|शुरुआती स्क्रीन|ابتدائی اسکرین|শুরুর স্ক্রিন|Pantalla inicial|شاشة البدء
Last tab|पिछला टैब|آخری ٹیب|শেষ ট্যাব|Última pestaña|آخر علامة تبويب
After four hours|चार घंटे बाद|چار گھنٹے بعد|চার ঘণ্টা পরে|Tras cuatro horas|بعد أربع ساعات
Recently visited|हाल में देखी गई साइटें|حال ہی میں ملاحظہ کیا|সম্প্রতি দেখা|Visitas recientes|المواقع الأخيرة
Show site shortcuts|साइट शॉर्टकट दिखाएँ|سائٹ شارٹ کٹ دکھائیں|সাইট শর্টকাট দেখান|Mostrar accesos directos|عرض اختصارات المواقع
Privacy report|निजता रिपोर्ट|رازداری رپورٹ|গোপনীয়তার রিপোর্ট|Informe de privacidad|تقرير الخصوصية
Appearance|रूप|ظاہری شکل|চেহারা|Apariencia|المظهر
App icon|ऐप आइकन|ایپ آئیکن|অ্যাপ আইকন|Icono de la aplicación|أيقونة التطبيق
Gestures|जेस्चर|اشارے|ইশারা|Gestos|الإيماءات
Background blur|बैकग्राउंड का धुंधलापन|پس منظر کا دھندلاپن|পটভূমির ঝাপসাভাব|Desenfoque de fondo|ضبابية الخلفية
Liquid glass blur|लिक्विड ग्लास का धुंधलापन|شیشے کا دھندلاپن|কাচের ঝাপসাভাব|Desenfoque del cristal|ضبابية الزجاج
Transparency|पारदर्शिता|شفافیت|স্বচ্ছতা|Transparencia|الشفافية
Refraction|अपवर्तन|انعطافِ نور|প্রতিসরণ|Refracción|الانكسار
Color separation|रंगों का अलगाव|رنگوں کی علیحدگی|রঙের বিভাজন|Separación de colores|فصل الألوان
Edge thickness|किनारे की मोटाई|کنارے کی موٹائی|প্রান্তের পুরুত্ব|Grosor del borde|سمك الحافة
Glass depth|काँच की गहराई|شیشے کی گہرائی|কাচের গভীরতা|Profundidad del cristal|عمق الزجاج
Shine|चमक|چمک|উজ্জ্বলতা|Brillo|اللمعان
Reset glass effects|ग्लास इफ़ेक्ट रीसेट करें|شیشے کے اثرات بحال کریں|কাচের প্রভাব রিসেট করুন|Restablecer efectos de cristal|إعادة ضبط تأثيرات الزجاج
Secure DNS|सुरक्षित DNS|محفوظ DNS|নিরাপদ DNS|DNS seguro|DNS آمن
Secure DNS · Automatic|सुरक्षित DNS · स्वचालित|محفوظ DNS · خودکار|নিরাপদ DNS · স্বয়ংক্রিয়|DNS seguro · Automático|DNS آمن · تلقائي
Use secure DNS|सुरक्षित DNS इस्तेमाल करें|محفوظ DNS استعمال کریں|নিরাপদ DNS ব্যবহার করুন|Usar DNS seguro|استخدام DNS آمن
Default|डिफ़ॉल्ट|ڈیفالٹ|ডিফল্ট|Predeterminado|افتراضي
Max|अधिकतम|زیادہ سے زیادہ|সর্বাধিক|Máximo|الحد الأقصى
Increased|बढ़ी हुई सुरक्षा|زیادہ تحفظ|বর্ধিত|Aumentado|معزز
Custom provider|कस्टम प्रदाता|حسب ضرورت فراہم کنندہ|কাস্টম প্রদানকারী|Proveedor personalizado|مزود مخصص
Test provider|प्रदाता जाँचें|فراہم کنندہ آزمائیں|প্রদানকারী পরীক্ষা করুন|Probar proveedor|اختبار المزود
Exceptions|अपवाद|استثنا|ব্যতিক্রম|Excepciones|الاستثناءات
Domain|डोमेन|ڈومین|ডোমেইন|Dominio|النطاق
Add exception|अपवाद जोड़ें|استثنا شامل کریں|ব্যতিক্রম যোগ করুন|Añadir excepción|إضافة استثناء
Android Private DNS|Android का निजी DNS|Android کا نجی DNS|Android ব্যক্তিগত DNS|DNS privado de Android|DNS الخاص بأندرويد
Android VPN settings|Android VPN सेटिंग्स|Android VPN ترتیبات|Android VPN সেটিংস|Ajustes VPN de Android|إعدادات VPN لأندرويد
Add VPN profile|VPN प्रोफ़ाइल जोड़ें|VPN پروفائل شامل کریں|VPN প্রোফাইল যোগ করুন|Añadir perfil VPN|إضافة ملف VPN
Connect|कनेक्ट करें|رابطہ کریں|সংযোগ করুন|Conectar|اتصال
Disconnect|डिस्कनेक्ट करें|رابطہ منقطع کریں|সংযোগ বিচ্ছিন্ন করুন|Desconectar|قطع الاتصال
Allowed|अनुमति है|اجازت ہے|অনুমোদিত|Permitido|مسموح
Not allowed|अनुमति नहीं है|اجازت نہیں|অনুমতি নেই|No permitido|غير مسموح
Always|हमेशा|ہمیشہ|সর্বদা|Siempre|دائمًا
Never|कभी नहीं|کبھی نہیں|কখনও নয়|Nunca|أبدًا
Standard|मानक|معیاری|মানক|Estándar|قياسي
Strict|सख्त|سخت|কঠোর|Estricto|صارم
Custom|कस्टम|حسب ضرورت|কাস্টম|Personalizado|مخصص
Quality|गुणवत्ता|معیار|গুণমান|Calidad|الجودة
Choose quality|गुणवत्ता चुनें|معیار چنیں|গুণমান বাছুন|Elegir calidad|اختر الجودة
Pause|रोकें|روکیں|বিরতি|Pausar|إيقاف مؤقت
Resume|फिर शुरू करें|جاری رکھیں|চালিয়ে যান|Reanudar|استئناف
Restart|दोबारा शुरू करें|دوبارہ شروع کریں|আবার শুরু করুন|Reiniciar|إعادة البدء
Retry|फिर कोशिश करें|دوبارہ کوشش کریں|আবার চেষ্টা করুন|Reintentar|إعادة المحاولة
Rename|नाम बदलें|نام بدلیں|নাম বদলান|Renombrar|إعادة التسمية
File name|फ़ाइल का नाम|فائل کا نام|ফাইলের নাম|Nombre de archivo|اسم الملف
Details|विवरण|تفصیلات|বিবরণ|Detalles|التفاصيل
Download|डाउनलोड करें|ڈاؤن لوڈ کریں|ডাউনলোড করুন|Descargar|تنزيل
Download location|डाउनलोड स्थान|ڈاؤن لوڈ کا مقام|ডাউনলোডের স্থান|Ubicación de descarga|مكان التنزيل
Find media|मीडिया खोजें|میڈیا تلاش کریں|মিডিয়া খুঁজুন|Buscar contenido multimedia|البحث عن وسائط
Listen to page|पेज सुनें|صفحہ سنیں|পাতা শুনুন|Escuchar página|الاستماع إلى الصفحة
Translate page|पेज का अनुवाद करें|صفحہ ترجمہ کریں|পাতা অনুবাদ করুন|Traducir página|ترجمة الصفحة
Summarize page|पेज का सारांश बनाएँ|صفحے کا خلاصہ بنائیں|পাতার সারাংশ তৈরি করুন|Resumir página|تلخيص الصفحة
Print|प्रिंट करें|پرنٹ کریں|প্রিন্ট করুন|Imprimir|طباعة
Save as PDF|PDF के रूप में सहेजें|PDF میں محفوظ کریں|PDF হিসেবে রাখুন|Guardar como PDF|حفظ بصيغة PDF
Save PDF|PDF सहेजें|PDF محفوظ کریں|PDF রাখুন|Guardar PDF|حفظ PDF
Open in app|ऐप में खोलें|ایپ میں کھولیں|অ্যাপে খুলুন|Abrir en aplicación|فتح في التطبيق
Add to shortcuts|शॉर्टकट में जोड़ें|شارٹ کٹس میں شامل کریں|শর্টকাটে যোগ করুন|Añadir a accesos directos|إضافة للاختصارات
Collections|संग्रह|مجموعے|সংগ্রহ|Colecciones|المجموعات
Save to collection|संग्रह में सहेजें|مجموعے میں محفوظ کریں|সংগ্রহে রাখুন|Guardar en colección|حفظ في مجموعة
Manage extensions|एक्सटेंशन प्रबंधित करें|ایکسٹینشنز سنبھالیں|এক্সটেনশন পরিচালনা|Gestionar extensiones|إدارة الإضافات
Report broken site|साइट की समस्या बताएँ|سائٹ کی خرابی بتائیں|সাইটের সমস্যা জানান|Informar de un fallo|الإبلاغ عن عطل في الموقع
Quit|बाहर निकलें|باہر نکلیں|বের হোন|Salir|خروج
Quit and clear data|डेटा मिटाकर बाहर निकलें|ڈیٹا مٹا کر نکلیں|ডেটা মুছে বের হোন|Salir y borrar datos|خروج ومسح البيانات
Protection off|सुरक्षा बंद|تحفظ بند|সুরক্ষা বন্ধ|Protección desactivada|الحماية متوقفة
You’re protected|आप सुरक्षित हैं|آپ محفوظ ہیں|আপনি সুরক্ষিত|Protección activa|أنت محمي
Username|उपयोगकर्ता नाम|صارف نام|ব্যবহারকারীর নাম|Usuario|اسم المستخدم
Password|पासवर्ड|پاس ورڈ|পাসওয়ার্ড|Contraseña|كلمة المرور
Save and connect|सहेजें और कनेक्ट करें|محفوظ کر کے جوڑیں|সংরক্ষণ করে সংযোগ করুন|Guardar y conectar|حفظ واتصال
Remove profile|प्रोफ़ाइल हटाएँ|پروفائل ہٹائیں|প্রোফাইল সরান|Eliminar perfil|إزالة الملف
Download file?|फ़ाइल डाउनलोड करें?|فائل ڈاؤن لوڈ کریں؟|ফাইল ডাউনলোড করবেন?|¿Descargar archivo?|تنزيل الملف؟
Batch download|एक साथ डाउनलोड|ایک ساتھ ڈاؤن لوڈ|একসাথে ডাউনলোড|Descarga por lotes|تنزيل دفعة
Clear|साफ़ करें|صاف کریں|পরিষ্কার করুন|Borrar|مسح
Filters|फ़िल्टर|فلٹرز|ফিল্টার|Filtros|الفلاتر
Browser menu|ब्राउज़र मेन्यू|براؤزر مینو|ব্রাউজার মেনু|Menú del navegador|قائمة المتصفح
Automatic|स्वचालित|خودکار|স্বয়ংক্রিয়|Automático|تلقائي
Manually|मैन्युअल|دستی|নিজে|Manualmente|يدويًا
New download|नया डाउनलोड|نیا ڈاؤن لوڈ|নতুন ডাউনলোড|Nueva descarga|تنزيل جديد
Device downloads|डिवाइस के डाउनलोड|آلے کے ڈاؤن لوڈز|ডিভাইসের ডাউনলোড|Descargas del dispositivo|تنزيلات الجهاز
Paste link|लिंक पेस्ट करें|لنک چسپاں کریں|লিঙ্ক পেস্ট করুন|Pegar enlace|لصق الرابط
File, media or social post URL|फ़ाइल, मीडिया या पोस्ट का पता|فائل، میڈیا یا پوسٹ کا لنک|ফাইল, মিডিয়া বা পোস্টের লিঙ্ক|URL de archivo, medio o publicación|رابط الملف أو الوسائط أو المنشور
All types|सभी प्रकार|تمام اقسام|সব ধরন|Todos los tipos|كل الأنواع
Language and translation tools|भाषा और अनुवाद के साधन|زبان اور ترجمے کے اوزار|ভাষা ও অনুবাদের সরঞ্জাম|Herramientas de idioma y traducción|أدوات اللغة والترجمة
Login forms and Android password manager|लॉगिन फ़ॉर्म और Android पासवर्ड मैनेजर|لاگ ان فارم اور Android پاس ورڈ مینیجر|লগইন ফর্ম ও Android পাসওয়ার্ড ম্যানেজার|Formularios y gestor de contraseñas de Android|نماذج الدخول ومدير كلمات مرور أندرويد
Addresses, payment cards and exceptions|पते, भुगतान कार्ड और अपवाद|پتے، ادائیگی کارڈ اور استثنا|ঠিকানা, পেমেন্ট কার্ড ও ব্যতিক্রম|Direcciones, tarjetas de pago y excepciones|العناوين وبطاقات الدفع والاستثناءات
Text size and website zoom|टेक्स्ट का आकार और वेबसाइट ज़ूम|متن کا سائز اور ویب زوم|লেখার আকার ও ওয়েবসাইট জুম|Tamaño del texto y zoom|حجم النص وتكبير الموقع
On-device highlights and gestures|डिवाइस पर मुख्य अंश और जेस्चर|آلے پر اہم نکات اور اشارے|ডিভাইসে মূল অংশ ও ইশারা|Destacados y gestos en el dispositivo|المقتطفات والإيماءات على الجهاز
Translations, highlights, listening and search|अनुवाद, मुख्य अंश, सुनना और खोज|ترجمہ، اہم نکات، سماعت اور تلاش|অনুবাদ, মূল অংশ, শোনা ও অনুসন্ধান|Traducciones, destacados, lectura y búsqueda|الترجمة والمقتطفات والاستماع والبحث
Velox is the default|Velox डिफ़ॉल्ट है|Velox ڈیفالٹ ہے|Velox ডিফল্ট|Velox es el predeterminado|Velox هو المتصفح الافتراضي
Choose Velox for web links|वेब लिंक के लिए Velox चुनें|ویب لنکس کے لیے Velox چنیں|ওয়েব লিঙ্কের জন্য Velox বাছুন|Elegir Velox para enlaces web|اختر Velox لروابط الويب
Private tabs and screenshot permissions|निजी टैब और स्क्रीनशॉट की अनुमतियाँ|نجی ٹیب اور اسکرین شاٹ کی اجازتیں|ব্যক্তিগত ট্যাব ও স্ক্রিনশটের অনুমতি|Pestañas privadas y permisos de captura|علامات التبويب الخاصة وأذونات لقطات الشاشة
Autoplay, permissions, cookies and exceptions|ऑटोप्ले, अनुमतियाँ, कुकी और अपवाद|خودکار پلے، اجازتیں، کوکیز اور استثنا|অটোপ্লে, অনুমতি, কুকি ও ব্যতিক্রম|Reproducción automática, permisos, cookies y excepciones|التشغيل التلقائي والأذونات وملفات تعريف الارتباط والاستثناءات
Choose which local data to remove|चुनें कि कौन सा स्थानीय डेटा मिटाना है|مقامی ڈیٹا حذف کرنے کا انتخاب کریں|কোন স্থানীয় ডেটা মুছবেন বাছুন|Elegir datos locales que se eliminarán|اختيار البيانات المحلية المراد حذفها
Review data sharing|डेटा शेयरिंग की समीक्षा करें|ڈیٹا شیئرنگ کا جائزہ لیں|ডেটা শেয়ারিং দেখুন|Revisar datos compartidos|مراجعة مشاركة البيانات
Report a problem on GitHub|GitHub पर समस्या बताएँ|GitHub پر مسئلہ بتائیں|GitHub এ সমস্যা জানান|Informar de un problema en GitHub|الإبلاغ عن مشكلة على GitHub
Version, updates and licenses|संस्करण, अपडेट और लाइसेंस|ورژن، اپ ڈیٹس اور لائسنس|সংস্করণ, আপডেট ও লাইসেন্স|Versión, actualizaciones y licencias|الإصدار والتحديثات والتراخيص
Storage, Wi-Fi, history and MP4 conversion|स्टोरेज, वाई-फ़ाई, इतिहास और MP4 रूपांतरण|ذخیرہ، وائی فائی، سرگزشت اور MP4 تبدیلی|স্টোরেজ, ওয়াই-ফাই, ইতিহাস ও MP4 রূপান্তর|Almacenamiento, wifi, historial y conversión a MP4|التخزين وواي فاي والسجل والتحويل إلى MP4
Inspect tabs from a computer|कंप्यूटर से टैब जाँचें|کمپیوٹر سے ٹیب چیک کریں|কম্পিউটার থেকে ট্যাব পরীক্ষা করুন|Inspeccionar pestañas desde un ordenador|فحص علامات التبويب من الكمبيوتر
Website files, tab previews and temporary media details|वेबसाइट फ़ाइलें, टैब पूर्वावलोकन और अस्थायी मीडिया विवरण|ویب فائلیں، ٹیب جھلکیاں اور عارضی میڈیا تفصیل|ওয়েব ফাইল, ট্যাবের প্রিভিউ ও অস্থায়ী মিডিয়া তথ্য|Archivos web, vistas previas y datos temporales de medios|ملفات المواقع ومعاينات التبويبات وبيانات الوسائط المؤقتة
Website isolation, preloading and media checks|वेबसाइट अलगाव, प्रीलोड और मीडिया जाँच|سائٹ کی علیحدگی، پیشگی لوڈ اور میڈیا جانچ|সাইট পৃথকীকরণ, প্রিলোড ও মিডিয়া পরীক্ষা|Aislamiento, precarga y comprobación multimedia|عزل المواقع والتحميل المسبق وفحص الوسائط
Release checks and ad filter downloads|अपडेट जाँच और विज्ञापन फ़िल्टर डाउनलोड|اپ ڈیٹ کی جانچ اور اشتہاری فلٹر ڈاؤن لوڈ|আপডেট পরীক্ষা ও বিজ্ঞাপন ফিল্টার ডাউনলোড|Buscar versiones y descargar filtros de anuncios|التحقق من الإصدارات وتنزيل فلاتر الإعلانات
Manage nearby device access in Android|Android में आस-पास के डिवाइस की पहुँच बदलें|Android میں قریبی آلات کی رسائی بدلیں|Android এ কাছের ডিভাইসের অনুমতি বদলান|Gestionar dispositivos cercanos en Android|إدارة الوصول إلى الأجهزة القريبة في أندرويد
Velox Extensions · Explore, install and manage|Velox एक्सटेंशन खोजें, इंस्टॉल करें और सँभालें|Velox ایکسٹینشنز تلاش، انسٹال اور منظم کریں|Velox এক্সটেনশন খুঁজুন, ইনস্টল ও পরিচালনা করুন|Explorar, instalar y gestionar extensiones de Velox|استكشاف إضافات Velox وتثبيتها وإدارتها
On · Filters and blocked domains|चालू · फ़िल्टर और रोके गए डोमेन|چالو · فلٹر اور مسدود ڈومین|চালু · ফিল্টার ও অবরুদ্ধ ডোমেইন|Activo · Filtros y dominios bloqueados|مفعّل · الفلاتر والنطاقات المحظورة
Off · Manage ad filters|बंद · विज्ञापन फ़िल्टर सँभालें|بند · اشتہاری فلٹر سنبھالیں|বন্ধ · বিজ্ঞাপন ফিল্টার পরিচালনা|Inactivo · Gestionar filtros|متوقف · إدارة فلاتر الإعلانات
Automatic · Based on network and region. Encryption may be unavailable.|स्वचालित · नेटवर्क और क्षेत्र पर निर्भर। एन्क्रिप्शन उपलब्ध न भी हो सकता है।|خودکار · نیٹ ورک اور علاقے کے مطابق۔ خفیہ کاری شاید دستیاب نہ ہو۔|স্বয়ংক্রিয় · নেটওয়ার্ক ও অঞ্চল অনুযায়ী। এনক্রিপশন নাও থাকতে পারে।|Automático según la red y la región. Puede faltar el cifrado.|تلقائي حسب الشبكة والمنطقة. قد لا يتوفر التشفير.
Selected provider only · Block lookup if unavailable, except listed domains.|सिर्फ़ चुना प्रदाता। अनुपलब्ध होने पर सूची के बाहर सभी डोमेन की खोज रोकें।|صرف منتخب فراہم کنندہ۔ عدم دستیابی پر درج ڈومینز کے علاوہ تلاش روکیں۔|শুধু নির্বাচিত প্রদানকারী। না পেলে তালিকার বাইরে সব ডোমেইনের অনুরোধ আটকান।|Solo el proveedor elegido. Si falla, bloquear consultas salvo las excepciones.|المزود المحدد فقط. عند تعذره تُحظر الاستعلامات عدا النطاقات المدرجة.
Selected provider first · Allow fallback to system DNS.|पहले चुना प्रदाता, विफल होने पर सिस्टम DNS।|پہلے منتخب فراہم کنندہ، ناکامی پر سسٹم DNS۔|আগে নির্বাচিত প্রদানকারী, ব্যর্থ হলে সিস্টেম DNS।|Primero el proveedor elegido y luego el DNS del sistema si falla.|المزود المحدد أولاً ثم DNS النظام عند الفشل.
DNS over HTTPS for GeckoView pages. Downloads and Android WebView use Android DNS.|GeckoView पेजों के लिए HTTPS पर DNS। डाउनलोड और Android WebView सिस्टम DNS इस्तेमाल करते हैं।|GeckoView صفحات کے لیے HTTPS پر DNS۔ ڈاؤن لوڈ اور Android WebView سسٹم DNS استعمال کرتے ہیں۔|GeckoView পাতার জন্য HTTPS দিয়ে DNS। ডাউনলোড ও Android WebView সিস্টেম DNS ব্যবহার করে।|DNS sobre HTTPS para GeckoView. Las descargas y Android WebView usan el DNS de Android.|DNS عبر HTTPS لصفحات GeckoView. تستخدم التنزيلات وAndroid WebView نظام DNS لأندرويد.
These domains use system DNS, even in Max mode.|ये डोमेन अधिकतम मोड में भी सिस्टम DNS इस्तेमाल करते हैं।|یہ ڈومین زیادہ سے زیادہ تحفظ میں بھی سسٹم DNS استعمال کرتے ہیں۔|সর্বাধিক মোডেও এই ডোমেইনগুলি সিস্টেম DNS ব্যবহার করে।|Estos dominios usan el DNS del sistema incluso en modo máximo.|تستخدم هذه النطاقات DNS النظام حتى في وضع الحد الأقصى.
Choose a provider|प्रदाता चुनें|فراہم کنندہ چنیں|প্রদানকারী বাছুন|Elegir proveedor|اختيار مزود
Provider hostname|प्रदाता का होस्टनाम|فراہم کنندہ کا ہوسٹ نام|প্রদানকারীর হোস্টনাম|Nombre de host del proveedor|اسم مضيف المزود
Open Private DNS settings|निजी DNS सेटिंग्स खोलें|نجی DNS ترتیبات کھولیں|ব্যক্তিগত DNS সেটিংস খুলুন|Abrir ajustes de DNS privado|فتح إعدادات DNS الخاص
Copy hostname|होस्टनाम कॉपी करें|ہوسٹ نام کاپی کریں|হোস্টনাম কপি করুন|Copiar nombre de host|نسخ اسم المضيف
Hostname copied|होस्टनाम कॉपी हुआ|ہوسٹ نام کاپی ہو گیا|হোস্টনাম কপি হয়েছে|Nombre de host copiado|تم نسخ اسم المضيف
Use an IKEv2 provider with username and password. Android routes device traffic through the VPN, which can replace another active VPN.|यूज़रनेम और पासवर्ड वाला IKEv2 प्रदाता इस्तेमाल करें। Android डिवाइस का ट्रैफ़िक VPN से भेजता है। इससे दूसरा सक्रिय VPN हट सकता है।|صارف نام اور پاس ورڈ والا IKEv2 فراہم کنندہ استعمال کریں۔ Android آلے کا ٹریفک VPN سے بھیجتا ہے جو دوسرے فعال VPN کی جگہ لے سکتا ہے۔|ব্যবহারকারীর নাম ও পাসওয়ার্ডসহ IKEv2 ব্যবহার করুন। Android ডিভাইসের ট্র্যাফিক VPN দিয়ে পাঠায়। এটি অন্য সক্রিয় VPN প্রতিস্থাপন করতে পারে।|Usa IKEv2 con usuario y contraseña. Android dirige el tráfico del dispositivo por la VPN, que puede sustituir a otra VPN activa.|استخدم مزود IKEv2 باسم مستخدم وكلمة مرور. يمرر أندرويد حركة الجهاز عبر VPN وقد يحل محل اتصال VPN آخر نشط.
Copy a DNS-over-TLS hostname, then paste and save it in Android settings. This affects the device.|DNS-over-TLS होस्टनाम कॉपी करें, फिर Android सेटिंग्स में पेस्ट करके सहेजें। यह पूरे डिवाइस पर लागू होगा।|DNS-over-TLS ہوسٹ نام کاپی کر کے Android ترتیبات میں پیسٹ اور محفوظ کریں۔ یہ پورے آلے پر لاگو ہوگا۔|DNS-over-TLS হোস্টনাম কপি করে Android সেটিংসে পেস্ট ও সংরক্ষণ করুন। পুরো ডিভাইসে প্রযোজ্য।|Copia el nombre de host DNS sobre TLS, pégalo y guárdalo en Android. Afecta a todo el dispositivo.|انسخ اسم مضيف DNS عبر TLS والصقه واحفظه في إعدادات أندرويد. يسري على الجهاز كله.
Daily at 7 AM|रोज़ सुबह 7 बजे|روز صبح ۷ بجے|প্রতিদিন সকাল ৭টায়|Cada día a las 7|يوميًا الساعة ٧ صباحًا
Adaptive|अनुकूल|خودکار|অভিযোজিত|Adaptativo|تكيفي
Tap a preview to set its theme. The options below change only the current theme.|प्रीव्यू दबाकर उस थीम का वॉलपेपर चुनें। नीचे के विकल्प सिर्फ़ मौजूदा थीम बदलते हैं।|متعلقہ تھیم کا وال پیپر چننے کے لیے تصویر دبائیں۔ نیچے کے اختیارات صرف موجودہ تھیم بدلتے ہیں۔|থিমের ওয়ালপেপার বেছে নিতে ছবিতে চাপুন। নিচের বিকল্প শুধু বর্তমান থিম বদলায়।|Toca una vista previa para elegir el fondo de ese tema. Las opciones siguientes solo cambian el tema activo.|اضغط على المعاينة لاختيار خلفية المظهر. الخيارات أدناه تغير المظهر الحالي فقط.
Interface style|इंटरफ़ेस शैली|انٹرفیس کا انداز|ইন্টারফেসের ধরন|Estilo de interfaz|نمط الواجهة
Liquid Glass|लिक्विड ग्लास|لیکویڈ گلاس|লিকুইড গ্লাস|Cristal líquido|زجاج سائل
Frosted Glass|फ्रॉस्टेड ग्लास|دھندلا شیشہ|ফ্রস্টেড গ্লাস|Cristal esmerilado|زجاج مصنفر
Solid|ठोस रंग|ٹھوس رنگ|নিরেট রং|Sólido|لون ثابت
Blur requires Android 12 or later.|ब्लर के लिए Android 12 या नया वर्ज़न चाहिए।|دھندلے اثر کے لیے Android 12 یا بعد کا ورژن درکار ہے۔|ঝাপসা করতে Android 12 বা পরের সংস্করণ দরকার।|El desenfoque requiere Android 12 o posterior.|يتطلب التمويه أندرويد 12 أو أحدث.
"""
