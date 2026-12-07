#!/usr/bin/env node
/**
 * Publishes agency-grade multi-language ASO metadata AND optionally promotes a versionCode to Google Play Production.
 *
 * Usage:
 *   node publish_aso_and_prod.js --validate-only          # Local char-limit & keyword-density check only
 *   node publish_aso_and_prod.js --publish                # Publish all 10 language listings + promote v396 to Production
 *   node publish_aso_and_prod.js --publish --listings-only
 */

const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PACKAGE_NAME = 'com.verse.feed';
const KEY_PATH = path.join(__dirname, 'play-api-key.json');
const PROMOTE_VERSION_CODE = '398';

const LISTINGS = {
    'en-US': {
        title: 'VerseFeed: Philosophy & Faith',
        shortDescription: 'Daily quotes from the Bible, Quran, Gita & Stoic philosophy with offline audio.',
        fullDescription: `Discover daily wisdom, timeless philosophy quotes, and sacred scriptures in one calm, distraction-free feed.

VerseFeed brings together short, meaningful verses and quotes from the world's great spiritual traditions and philosophical thinkers so you can reflect, learn, and find inner peace every day—without getting lost in massive books.

Swipe through a peaceful daily quote and verse of the day feed, tap any passage for a clear plain-English explanation, or open full sacred books to read chapter by chapter anytime—with built-in audio narration and full offline access.

SACRED SCRIPTURES & WORLD TRADITIONS
• Christianity: Holy Bible (Old & New Testament Bible verses and complete chapters)
• Islam: Holy Quran (Al-Quran verses) and authentic Hadith collections
• Hinduism: Bhagavad Gita shlokas, Upanishads, and timeless Vedic wisdom
• Buddhism: Dhammapada quotes and classical Buddhist sutras
• Judaism: Torah passages and traditional Jewish scripture
• Sikhism: Guru Granth Sahib (Gurbani) daily wisdom
• Philosophy & Stoicism: Daily Stoic quotes from Marcus Aurelius, Seneca, Epictetus, Socrates, and classic philosophy books

DESIGNED FOR MINDFUL READING & LISTENING
• Personalized Daily Feed: Choose exactly which religions, books, or philosophy topics appear in your feed—focus on one faith like Bible study, Quran reading, Bhagavad Gita reflection, or Stoic philosophy, or explore comparative wisdom side by side.
• Plain-Language Explanations: Tap any verse or quote to read a short, clear explanation of its meaning and context.
• Full Book Library: Dive deeper into complete sacred texts and philosophy chapters whenever a quote sparks your curiosity.
• Voice Narration & Ambient Audio: Listen to verses and quotes read aloud with soothing background audio for morning reflection, study, or winding down before sleep.
• Save & Organize Bookmarks: Collect your favorite daily quotes and verses into custom folders, synced across devices when you sign in.
• Gentle Daily Reminder: Receive one thoughtful morning verse notification to start your day with clarity and calm.
• Share Clean Quote Cards: Share meaningful philosophy quotes and scripture passages with friends and family in one tap.
• Offline Reading & Multiple Languages: Enjoy offline reading and offline audio in English, Bengali, Hindi, Arabic, Spanish, Portuguese, French, Indonesian, German, Turkish, and more.

A QUIET SPACE TO THINK
VerseFeed is not here to tell you what to believe. Whether you are seeking spiritual reflection, Stoic mental resilience, daily quotes for mindfulness, or a deeper understanding of world religions, VerseFeed gives you a calm space to read, listen, and reflect every day.

Questions or ideas? Reach out anytime at versefeed.support@gmail.com—every message is read.`
    },

    'bn-BD': {
        title: 'VerseFeed: দর্শন ও ধর্মবাণী',
        shortDescription: 'কুরআন, হাদিস, গীতা, বাইবেল ও দর্শনের বাণী—অডিও ও অফলাইন পড়ার সুবিধা।',
        fullDescription: `প্রতিদিন শান্ত মনে পড়ুন বিশ্বধর্ম ও কালজয়ী দর্শনের বাণী—একই অ্যাপে, কোনো ঝামেলা ছাড়াই।

VerseFeed আপনাকে দেয় কুরআন, হাদিস, ভগবদ্গীতা, বাইবেল, ত্রিপিটক ও বিশ্ববিখ্যাত দার্শনিকদের বাছাই করা উক্তি ও শ্লোক—একটি শান্ত, সুন্দর সোয়াইপ ফিডে। কোনো বাণীর অর্থ বুঝতে চাইলে শুধু ট্যাপ করলেই সহজ ভাষায় তার ব্যাখ্যা দেখতে পারবেন।

এক অ্যাপেই ধর্মগ্রন্থ ও দর্শন
• ইসলাম: পবিত্র কুরআন ও সহিহ হাদিস সংকলন
• হিন্দুধর্ম: শ্রীমদ্ভগবদ্গীতা ও উপনিষদের বাণী
• খ্রিস্টধর্ম: পবিত্র বাইবেলের বাণী ও অধ্যায়
• বৌদ্ধধর্ম: ধম্মপদ ও বৌদ্ধ সূত্র
• ইহুদি ও শিখধর্ম: তোরাহ এবং গুরু গ্রন্থ সাহিব
• দর্শন ও স্টোইসিজম: মার্কাস অরেলিয়াস, সেনেকা, সক্রেটিস ও কালজয়ী দার্শনিক চিন্তাধারা

আপনার প্রতিদিনের পাঠ ও মানসিক প্রশান্তির জন্য
• নিজের পছন্দমতো ফিড: কোন ধর্ম বা দর্শনের বাণী পড়তে চান তা নিজেই বেছে নিন।
• সহজ ভাষায় ব্যাখ্যা: যেকোনো বাণীতে ট্যাপ করে তার মূল অর্থ ও প্রেক্ষাপট জানুন।
• সম্পূর্ণ বই পড়ার লাইব্রেরি: পছন্দের গ্রন্থগুলো অধ্যায় ধরে ধরে পড়ুন যেকোনো সময়।
• অডিও ও শান্ত মিউজিক: বাণীগুলো অডিওতে শুনুন শান্ত ব্যাকগ্রাউন্ড মিউজিকের সাথে।
• সেভ ও ফোল্ডার: পছন্দের উক্তি বুকমার্ক করে নিজের ফোল্ডারে সাজিয়ে রাখুন এবং বন্ধুদের সাথে শেয়ার করুন।
• প্রতিদিনের নোটিফিকেশন: সকালে একটি সুন্দর বাণী দিয়ে দিন শুরু করুন।
• অফলাইন ও বহুভাষা সুবিধা: বাংলা, ইংরেজি, আরবি, হিন্দিসহ বিভিন্ন ভাষায় পড়ুন ইন্টারনেট ছাড়াই।

কোনো মতামত বা পরামর্শ থাকলে আমাদের ইমেইল করুন: versefeed.support@gmail.com`
    },

    'hi-IN': {
        title: 'VerseFeed: गीता, दर्शन व विचार',
        shortDescription: 'भगवद्गीता, कुरान, बाइबल और स्टोइक दर्शन के दैनिक विचार, ऑडियो और ऑफलाइन पाठ।',
        fullDescription: `एक शांत और सरल ऐप में पढ़ें विश्व के महान धर्मग्रंथों और अमर दर्शन के दैनिक अनमोल विचार।

VerseFeed आपके लिए भगवद्गीता के श्लोक, बाइबल, कुरान, धम्मपद, गुरु ग्रंथ साहिब और महान दार्शनिकों के अनमोल वचन एक सुंदर स्वाइप फीड में लाता है—ताकि आप हर दिन कुछ मिनटों में मानसिक शांति, स्पष्टता और प्रेरणा पा सकें।

प्रमुख धर्मग्रंथ और दर्शन एक ही जगह
• हिंदू धर्म: श्रीमद्भगवद्गीता, उपनिषद और प्राचीन भारतीय ज्ञान
• इस्लाम: पवित्र कुरान और प्रमुख हदीस संग्रह
• ईसाई धर्म: पवित्र बाइबल की आयतें और अध्याय
• बौद्ध धर्म: धम्मपद और बौद्ध सूत्र
• सिख व यहूदी धर्म: गुरु ग्रंथ साहिब (गुरबाणी) और तोराह
• दर्शन व स्टोइसिज्म: मार्कस ऑरेलियस, सेनेका, सुकरात और जीवन दर्शन

शांत पठन और श्रवण के लिए विशेष सुविधाएं
• अपनी पसंद की फीड: चुनें कि आप कौन से ग्रंथ या दर्शन के विचार पढ़ना चाहते हैं।
• सरल व्याख्या: किसी भी श्लोक या उद्धरण पर टैप करें और उसका आसान अर्थ समझें।
• संपूर्ण पुस्तक लाइब्रेरी: पूरे ग्रंथों को अध्याय दर अध्याय कभी भी पढ़ें।
• ऑडियो और शांत संगीत: सुबह के ध्यान या रात को आराम करते समय श्लोक सुनें।
• बुकमार्क और शेयर: पसंदीदा विचारों को फ़ोल्डर में सहेजें और दोस्तों के साथ साझा करें।
• दैनिक सुबह रिमाइंडर: हर सुबह एक प्रेरक विचार के साथ दिन की शुरुआत करें।
• ऑफलाइन पठन और कई भाषाएं: हिंदी, अंग्रेजी, बांग्ला, अरबी और अन्य भाषाओं में पढ़ें।

संपर्क व सुझाव: versefeed.support@gmail.com`
    },

    'id': {
        title: 'VerseFeed: Filsafat & Iman',
        shortDescription: 'Kutipan harian Al-Quran, Hadis, Alkitab, Gita & filsafat Stoik dengan audio.',
        fullDescription: `Temukan hikmah harian, kutipan filsafat, dan ayat kitab suci dalam satu ruang baca yang tenang dan bebas gangguan.

VerseFeed menghadirkan bacaan singkat yang bermakna dari Al-Quran, Hadis, Alkitab, Bhagavad Gita, Dhammapada, hingga filsafat Stoikisme—cukup geser kartu untuk membaca, ketuk untuk memahami maknanya, atau buka kitab lengkap bab demi bab kapan saja secara offline.

KITAB SUCI & FILSAFAT DUNIA DALAM SATU APLIKASI
• Islam: Ayat Al-Quran pilihan dan kumpulan Hadis shahih
• Kristen: Ayat Alkitab harian dan kitab lengkap
• Hindu: Bhagavad Gita dan kebijaksanaan klasik
• Buddha: Dhammapada dan sutra klasik
• Yahudi & Sikh: Taurat dan Guru Granth Sahib
• Filsafat & Stoikisme: Marcus Aurelius, Seneca, Epictetus, dan pemikir besar dunia

FITUR UNTUK KETENANGAN & REFLEKSI HARIAN
• Feed Sesuai Pilihanmu: Atur tradisi, kitab, atau topik filsafat yang ingin kamu baca setiap hari.
• Penjelasan Sederhana: Ketuk kutipan atau ayat mana saja untuk melihat penjelasan singkat dan konteksnya.
• Perpustakaan Buku Lengkap: Baca kitab suci dan teks filsafat secara lengkap per bab.
• Audio & Musik Latar Menenangkan: Dengarkan kutipan dibacakan dengan suara jernih dan musik lembut untuk refleksi pagi atau sebelum tidur.
• Simpan & Bagikan: Kumpulkan kutipan favorit ke dalam folder pribadi dan bagikan kartu kutipan ke teman.
• Pengingat Harian: Mulai pagi dengan satu kutipan penuh makna.
• Baca Offline & Multibahasa: Tetap nyaman digunakan tanpa internet dan mendukung banyak bahasa.

Ada masukan atau pertanyaan? Hubungi kami di versefeed.support@gmail.com.`
    },

    'es-419': {
        title: 'VerseFeed: Filosofía y Fe',
        shortDescription: 'Frases diarias de la Biblia, Corán, Gita y filosofía estoica con audio offline.',
        fullDescription: `Encuentra sabiduría diaria, filosofía estoica y textos sagrados en un espacio tranquilo y sin distracciones.

VerseFeed reúne versículos y citas breves de las grandes tradiciones espirituales y filosóficas del mundo para ayudarte a reflexionar, encontrar paz interior y empezar cada día con claridad.

TEXTOS SAGRADOS Y FILOSOFÍA EN UNA SOLA APP
• Cristianismo: Versículos de la Santa Biblia y lectura completa por capítulos
• Islam: El Sagrado Corán y colecciones de Hadices
• Hinduismo: Bhagavad Gita y sabiduría clásica
• Budismo: Dhammapada y sutras budistas
• Judaísmo y Sijismo: La Torá y el Guru Granth Sahib
• Filosofía y Estoicismo: Marco Aurelio, Séneca, Epicteto y grandes pensadores clásicos

DISEÑADO PARA LEER Y ESCUCHAR CON CALMA
• Feed personalizado: Elige exactamente qué libros, religiones o corrientes filosóficas quieres ver.
• Explicaciones claras: Toca cualquier versículo o frase para leer una explicación breve y sencilla.
• Biblioteca completa: Abre los libros enteros y lee capítulo por capítulo cuando quieras profundizar.
• Audio y música ambiental: Escucha citas leídas en voz alta con música relajante para estudiar o descansar.
• Carpetas y favoritos: Guarda tus frases preferidas, sincronízalas con tu cuenta y compártelas fácilmente.
• Recordatorio matutino: Recibe una cita diaria para empezar la mañana con serenidad.
• Lectura sin conexión y varios idiomas: Funciona offline y está disponible en español, inglés y muchos idiomas más.

¿Dudas o sugerencias? Escríbenos a versefeed.support@gmail.com.`
    },

    'pt-BR': {
        title: 'VerseFeed: Filosofia e Fé',
        shortDescription: 'Frases diárias da Bíblia, Alcorão, Gita e filosofia estoica com áudio offline.',
        fullDescription: `Descubra sabedoria diária, filosofia estoica e versículos sagrados em um feed calmo e sem distrações.

O VerseFeed reúne citações e versículos inspiradores das maiores tradições espirituais e filosóficas do mundo para ajudar você a refletir, cultivar paz interior e começar o dia com mais clareza.

ESCRITURAS SAGRADAS E FILOSOFIA EM UM SÓ LUGAR
• Cristianismo: Versículos da Bíblia Sagrada e leitura completa por capítulos
• Islamismo: Alcorão Sagrado e coletâneas de Hadith
• Hinduísmo: Bhagavad Gita e textos clássicos
• Budismo: Dhammapada e sutras budistas
• Judaísmo e Siquismo: Torá e Guru Granth Sahib
• Filosofia e Estoicismo: Marco Aurélio, Sêneca, Epicteto e grandes pensadores

FEITO PARA LEITURA E ESCUTA TRANQUILA
• Feed personalizado: Escolha exatamente quais religiões, livros ou temas de filosofia deseja acompanhar.
• Explicações simples: Toque em qualquer versículo ou frase para entender seu significado e contexto.
• Biblioteca completa: Leia livros inteiros capítulo por capítulo sempre que quiser se aprofundar.
• Narração em áudio e música ambiente: Ouça frases em voz alta com trilhas suaves para meditar ou relaxar.
• Favoritos e pastas: Organize suas citações preferidas e compartilhe cartões bonitos com amigos.
• Lembrete diário: Receba um versículo ou reflexão toda manhã.
• Leitura offline e vários idiomas: Leia sem internet em português, inglês e diversos outros idiomas.

Sugestões ou suporte: versefeed.support@gmail.com.`
    },

    'ar': {
        title: 'VerseFeed: فلسفة وآيات يومية',
        shortDescription: 'آيات وحكم يومية من القرآن والحديث والفلسفة والكتب السماوية مع صوت بدون نت.',
        fullDescription: `اكتشف الحكمة اليومية والفلسفة الخالدة والنصوص الروحية في مساحة قراءة هادئة وبسيطة بعيدًا عن التشتيت.

يجمع تطبيق VerseFeed مختارات يومية من القرآن الكريم والأحاديث النبوية، إلى جانب نصوص الفلسفة الرواقية وحكم الثقافات والأديان العالمية، في بطاقات أنيقة سهلة التصفح تمنحك لحظة تأمل وهدوء كل يوم.

الكتب والنصوص والحكمة في تطبيق واحد
• الإسلام: آيات من القرآن الكريم ومختارات من الأحاديث الصحيحة
• الفلسفة والرواقية: ماركوس أوريليوس، سينيكا، وإبكتيتوس وأبرز فلاسفة التاريخ
• النصوص العالمية: الكتاب المقدس، البهاغافاد غيتا، الدهامابادا، والتوراة لمن يهتم بالمعرفة والمقارنة

مصمم للقراءة والاستماع بهدوء
• تخصيص كامل للمحتوى: اختر المواضيع والكتب التي تفضل ظهورها في صفحتك اليومية.
• شرح مبسط فوري: اضغط على أي نص أو حكمة لقراءة شرح واضح وسهل لمعناها وسياقها.
• مكتبة كتب كاملة: اقرأ السور والفصول الكاملة متى أردت التعمق.
• استماع صوتي وموسيقى هادئة: استمع للنصوص مقروءة بصوت واضح مع خلفية صوتية مريحة للتأمل.
• المفضلة والمجلدات: احفظ اقتباساتك المفضلة ورتبها في مجلدات وشاركها بلمسة واحدة.
• تذكير صباحي لطيف: ابدأ يومك بحكمة يومية ملهمة.
• قراءة بدون إنترنت وبعدة لغات: يعمل أوفلاين ويدعم العربية والإنجليزية ولغات عديدة.

للتواصل والاقتراحات: versefeed.support@gmail.com`
    },

    'fr-FR': {
        title: 'VerseFeed: Philosophie & Foi',
        shortDescription: 'Citations de stoïcisme, Bible, Coran et Gita avec lecture audio hors ligne.',
        fullDescription: `Découvrez chaque jour la sagesse intemporelle de la philosophie et des textes sacrés dans un espace calme et épuré.

VerseFeed rassemble des citations inspirantes et des passages essentiels issus des grandes traditions spirituelles et philosophiques du monde. Faites défiler votre fil quotidien, touchez un passage pour lire une explication claire, ou explorez les livres complets chapitre par chapitre, même hors ligne.

TEXTES SACRÉS & PHILOSOPHIE DANS UNE SEULE APP
• Philosophie & Stoïcisme : Marc Aurèle, Sénèque, Épictète, Socrate et penseurs classiques
• Christianisme : Versets de la Sainte Bible et lecture par chapitres
• Islam : Saint Coran et recueils de Hadiths
• Hindouisme : Bhagavad Gita et sagesse védique
• Bouddhisme : Dhammapada et sutras classiques
• Judaïsme & Sikhisme : Torah et Guru Granth Sahib

CONÇU POUR UNE LECTURE APAISÉE
• Fil personnalisé : Choisissez librement les traditions, livres ou courants philosophiques qui vous inspirent.
• Explications simples : Touchez n'importe quelle citation pour en comprendre le sens et le contexte.
• Bibliothèque complète : Plongez dans des chapitres entiers dès qu'un passage éveille votre curiosité.
• Lecture audio & ambiance calme : Écoutez les citations lues à voix haute avec une musique douce.
• Favoris & dossiers : Sauvegardez vos passages préférés et partagez-les facilement.
• Rappel matinal : Commencez la journée avec une pensée inspirante.
• Hors ligne & multilingue : Disponible en français, anglais et de nombreuses autres langues.

Questions ou idées : versefeed.support@gmail.com`
    },

    'de-DE': {
        title: 'VerseFeed: Glaube & Weisheit',
        shortDescription: 'Tägliche Zitate aus Stoizismus, Philosophie, Bibel, Koran & Gita – auch offline.',
        fullDescription: `Entdecke tägliche Weisheit, zeitlose Philosophie und heilige Schriften in einem ruhigen, ablenkungsfreien Feed.

VerseFeed vereint kurze, tiefgründige Zitate und Verse aus den großen spirituellen Traditionen und philosophischen Werken der Menschheit. Wische entspannt durch deinen täglichen Feed, tippe auf einen Text für eine verständliche Erklärung oder lies ganze Bücher Kapitel für Kapitel – auch offline.

PHILOSOPHIE & WELTRELIGIONEN IN EINER APP
• Philosophie & Stoizismus: Marc Aurel, Seneca, Epiktet, Sokrates und klassische Denker
• Christentum: Verse aus der Bibel und vollständige Kapitel
• Islam: Koran und klassische Hadith-Sammlungen
• Hinduismus: Bhagavad Gita und zeitlose Weisheit
• Buddhismus: Dhammapada und klassische Sutras
• Judentum & Sikhismus: Tora und Guru Granth Sahib

FÜR ACHTSAMES LESEN & ZUHÖREN GEMACHT
• Persönlicher Feed: Wähle genau aus, welche Philosophien, Bücher oder Traditionen angezeigt werden.
• Klare Erklärungen: Tippe auf jeden Vers für eine kurze, leicht verständliche Einordnung.
• Vollständige Bibliothek: Vertiefe dein Wissen mit kompletten Büchern und Kapiteln.
• Vorlesefunktion & ruhige Klänge: Höre Zitate unterwegs oder am Abend mit sanfter Hintergrundmusik.
• Lesezeichen & Ordner: Speichere deine Lieblingszitate und teile sie mit Freunden.
• Tägliche Erinnerung: Starte jeden Morgen mit einem ruhigen Gedanken.
• Offline & mehrsprachig: Funktioniert ohne Internet in Deutsch, Englisch und vielen weiteren Sprachen.

Fragen oder Feedback: versefeed.support@gmail.com`
    },

    'tr-TR': {
        title: 'VerseFeed: Felsefe ve İnanç',
        shortDescription: 'Kur\'an, Hadis, Stoacı felsefe, İncil ve Gita\'dan günlük sözler ve sesli okuma.',
        fullDescription: `Sakin ve dikkat dağıtmayan tek bir akışta günlük bilgelik, zamansız felsefe ve kutsal metinleri keşfedin.

VerseFeed, dünyanın büyük manevi geleneklerinden ve filozoflarından anlamlı sözleri ve ayetleri bir araya getirir. Her gün birkaç dakikada ilham alın, merak ettiğiniz sözün sade açıklamasını tek dokunuşla okuyun veya tam kitapları bölüm bölüm çevrimdışı inceleyin.

KUTSAL METİNLER VE FELSEFE TEK UYGULAMADA
• İslam: Kur'an-ı Kerim ayetleri ve sahih Hadis derlemeleri
• Felsefe ve Stoacılık: Marcus Aurelius, Seneca, Epiktetos ve klasik düşünürler
• Hristiyanlık: İncil ayetleri ve bölümleri
• Hinduizm: Bhagavad Gita ve klasik bilgelik metinleri
• Budizm: Dhammapada ve klasik sutralar
• Yahudilik ve Sihizm: Tevrat ve Guru Granth Sahib

HUZURLU OKUMA VE DİNLEME DENEYİMİ
• Kişiselleştirilmiş Akış: Hangi din, kitap veya felsefe konularını görmek istediğinizi siz seçin.
• Sade Açıklamalar: Herhangi bir söze dokunarak anlamını ve bağlamını hemen öğrenin.
• Tam Kitap Kütüphanesi: Dilediğiniz zaman kitapları bölüm bölüm okuyun.
• Sesli Okuma ve Sakin Müzik: Sabah tefekkürü veya gece dinlenmesi için sesli anlatımla dinleyin.
• Klasörler ve Paylaşım: Sevdiğiniz sözleri kaydedin, düzenleyin ve kolayca paylaşın.
• Günlük Hatırlatıcı: Güne anlamlı bir sözle başlayın.
• Çevrimdışı ve Çok Dilli: İnternetsiz çalışır; Türkçe, İngilizce ve birçok dili destekler.

Öneri ve destek için: versefeed.support@gmail.com`
    },

    'ur': {
        title: 'VerseFeed: فلسفہ اور حکمت',
        shortDescription: 'قرآن، حدیث، فلسفہ اور عالمی صحیفوں کے روزانہ اقوال مع آڈیو اور آف لائن مطالعہ۔',
        fullDescription: `روزانہ حکمت، لازوال فلسفہ اور مقدس صحیفوں کا مطالعہ کریں—ایک پرسکون اور سادہ ایپ میں۔

VerseFeed قرآن مجید، احادیث مبارکہ، فلسفہ رواقیت (Stoicism) اور عالمی مذاہب و مفکرین کے منتخب اقوال کو ایک خوبصورت سوائیپ فیڈ میں پیش کرتا ہے تاکہ آپ ہر روز چند منٹ سکون اور غور و فکر میں گزار سکیں۔

مقدس کتب اور فلسفہ ایک جگہ
• اسلام: قرآن کریم کی آیات اور مستند احادیث کے مجموعے
• فلسفہ اور اسٹوئسزم: مارکس اوریلیس، سینیکا، سقراط اور عظیم مفکرین کے اقوال
• عالمی صحیفے: بائبل، بھگود گیتا، دھمپد، تورات اور گرو گرنتھ صاحب کا مطالعہ

پرسکون مطالعہ اور سماعت کی سہولیات
• اپنی پسند کی فیڈ: منتخب کریں کہ آپ کون سی کتابیں یا فلسفہ پڑھنا چاہتے ہیں۔
• آسان تشریح: کسی بھی آیت یا قول پر ٹیپ کر کے اس کا سادہ مطلب اور سیاق و سباق جانیں۔
• مکمل کتب لائبریری: مکمل ابواب اور سورتیں کسی بھی وقت ترتیب سے پڑھیں۔
• آڈیو اور پرسکون موسیقی: اقوال کو واضح آواز اور ہلکی موسیقی کے ساتھ سنیں۔
• بک مارکس اور شیئرنگ: پسندیدہ اقوال فولڈرز میں محفوظ کریں اور دوستوں کے ساتھ شیئر کریں۔
• آف لائن اور کثیر لسانی: انٹرنیٹ کے بغیر اردو، انگریزی، عربی اور دیگر زبانوں میں مطالعہ کریں۔

رابطہ اور تجاویز: versefeed.support@gmail.com`
    },

    'ms': {
        title: 'VerseFeed: Falsafah & Iman',
        shortDescription: 'Petikan harian Al-Quran, Hadis, falsafah Stoik & kitab dengan audio offline.',
        fullDescription: `Temui hikmah harian, falsafah abadi, dan petikan kitab suci dalam satu suapan bacaan yang tenang tanpa gangguan.

VerseFeed menghimpunkan ayat dan petikan bermakna daripada Al-Quran, Hadis, falsafah Stoik, Alkitab, Bhagavad Gita, dan tradisi dunia supaya anda boleh merenung serta mencari ketenangan setiap hari.

KITAB SUCI & FALSAFAH DALAM SATU APLIKASI
• Islam: Ayat Al-Quran pilihan dan koleksi Hadis sahih
• Falsafah & Stoikisme: Marcus Aurelius, Seneca, Epictetus dan pemikir klasik
• Tradisi Dunia: Alkitab, Bhagavad Gita, Dhammapada, Taurat dan Guru Granth Sahib

DIREKA UNTUK BACAAN & PENDENGARAN TENANG
• Suapan Peribadi: Pilih sendiri tradisi, buku atau topik falsafah yang ingin dibaca.
• Penerangan Mudah: Ketik mana-mana petikan untuk memahami maksud dan konteksnya dengan jelas.
• Perpustakaan Buku Penuh: Baca bab demi bab pada bila-bila masa.
• Audio & Muzik Latar: Dengarkan bacaan suara bersama muzik menenangkan.
• Penanda Buku & Kongsi: Simpan petikan kegemaran dalam folder dan kongsi kad petikan dengan rakan.
• Bacaan Offline & Pelbagai Bahasa: Berfungsi tanpa internet dalam Bahasa Melayu, Inggeris, Arab dan banyak lagi.

Maklum balas atau cadangan: versefeed.support@gmail.com`
    },

    'fil': {
        title: 'VerseFeed: Pilosopiya at Faith',
        shortDescription: 'Araw-araw na sipi mula sa Bibliya, Quran, Gita at Stoic philosophy offline.',
        fullDescription: `Tuklasin ang araw-araw na karunungan, pilosopiya, at banal na kasulatan sa isang tahimik at payapang feed.

Pinagsasama ng VerseFeed ang maiikli at makabuluhang talata mula sa Bibliya, Quran, Bhagavad Gita, Dhammapada, at Stoic philosophy upang makapagnilay at makahanap ng kapayapaan araw-araw—kahit offline.

BANAL NA KASULATAN AT PILOSOPIYA SA ISANG APP
• Kristiyanismo: Mga talata at buong kabanata ng Banal na Bibliya
• Pilosopiya at Stoicism: Marcus Aurelius, Seneca, Epictetus, at Socrates
• Mga Tradisyon ng Mundo: Quran at Hadith, Bhagavad Gita, Dhammapada, Torah, at Guru Granth Sahib

GINAWA PARA SA MAPAYAPANG PAGBABASA AT PAKIKINIG
• Personalized na Feed: Piliin kung aling mga aklat, pananampalataya, o pilosopiya ang gusto mong makita.
• Malinaw na Paliwanag: I-tap ang anumang talata upang mabasa ang simpleng paliwanag ng kahulugan nito.
• Buong Aklatan: Basahin ang kumpletong mga kabanata anumang oras.
• Audio at Ambient Music: Pakinggan ang mga sipi na binabasa nang malakas habang nagpapahinga.
• Bookmarks at Pagbabahagi: I-save ang paboritong quotes sa sariling folders at i-share sa mga kaibigan.
• Offline Reading: Gumagana kahit walang internet sa iba't ibang wika.

Suporta at mungkahi: versefeed.support@gmail.com`
    },

    'it-IT': {
        title: 'VerseFeed: Filosofia e Fede',
        shortDescription: 'Citazioni quotidiane da stoicismo, Bibbia, Corano e Gita con audio offline.',
        fullDescription: `Scopri saggezza quotidiana, filosofia senza tempo e testi sacri in un unico feed calmo e privo di distrazioni.

VerseFeed raccoglie brevi passaggi significativi dalle grandi tradizioni spirituali e dai pensatori filosofici del mondo per aiutarti a riflettere, imparare e trovare pace interiore ogni giorno.

TESTI SACRI E FILOSOFIA IN UN'UNICA APP
• Filosofia e Stoicismo: Marco Aurelio, Seneca, Epitteto, Socrate e classici del pensiero
• Cristianesimo: Versetti della Sacra Bibbia e lettura completa per capitoli
• Islam: Sacro Corano e raccolte di Hadith
• Tradizioni orientali ed ebraiche: Bhagavad Gita, Dhammapada, Torah e Guru Granth Sahib

PENSATA PER UNA LETTURA E UN ASCOLTO SERENI
• Feed personalizzato: Scegli liberamente quali filosofie, libri o tradizioni seguire.
• Spiegazioni semplici: Tocca qualsiasi versetto o citazione per leggerne il significato e il contesto.
• Libreria completa: Leggi i libri interi capitolo per capitolo quando desideri approfondire.
• Lettura audio e musica rilassante: Ascolta i passaggi letti ad alta voce con sottofondo rilassante.
• Segnalibri e cartelle: Salva le tue citazioni preferite e condividi eleganti card con gli amici.
• Lettura offline e multilingua: Funziona senza connessione internet in italiano, inglese e molte altre lingue.

Domande o suggerimenti: versefeed.support@gmail.com`
    }
};

const PROD_RELEASE_NOTES = [
    {
        language: 'en-US',
        text: '• Upgraded quote-sharing cards with cleaner typography and dark/light themes\n• Smoother daily feed swiping and improved Books chapter reading\n• Full-screen display polish and stability improvements'
    },
    {
        language: 'bn-BD',
        text: '• বাণী শেয়ার করার কার্ড আরও সুন্দর ও আকর্ষণীয় করা হয়েছে\n• প্রতিদিনের ফিড ও বই পড়ার অভিজ্ঞতা আরও মসৃণ করা হয়েছে\n• পারফরম্যান্স ও স্থায়িত্ব উন্নয়ন'
    }
];

function base64UrlEncode(input) {
    const buf = Buffer.isBuffer(input) ? input : Buffer.from(String(input), 'utf8');
    return buf.toString('base64').replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
}

async function getAccessToken(sa) {
    const now = Math.floor(Date.now() / 1000);
    const unsigned = `${base64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }))}.${base64UrlEncode(JSON.stringify({
        iss: sa.client_email,
        scope: 'https://www.googleapis.com/auth/androidpublisher',
        aud: sa.token_uri || 'https://oauth2.googleapis.com/token',
        iat: now,
        exp: now + 3600
    }))}`;
    const sig = base64UrlEncode(crypto.createSign('RSA-SHA256').update(unsigned).sign(sa.private_key));
    const resp = await fetch(sa.token_uri || 'https://oauth2.googleapis.com/token', {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
            grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
            assertion: `${unsigned}.${sig}`
        })
    });
    const json = await resp.json();
    if (!resp.ok || !json.access_token) {
        throw new Error(`OAuth failed (${resp.status}): ${JSON.stringify(json)}`);
    }
    return json.access_token;
}

function validateAllListings() {
    let ok = true;
    console.log(`=== VALIDATING ALL ${Object.keys(LISTINGS).length} STORE LISTINGS ===`);
    for (const [lang, item] of Object.entries(LISTINGS)) {
        const tLen = [...item.title].length;
        const sLen = [...item.shortDescription].length;
        const fLen = [...item.fullDescription].length;
        const bad = tLen > 30 || sLen > 80 || fLen > 4000;
        if (bad) ok = false;
        console.log(`${bad ? 'FAIL' : 'OK  '} [${lang}] title=${tLen}/30 | short=${sLen}/80 | full=${fLen}/4000 | "${item.title}"`);
    }

    // Check English keyword density (target <= 3.5% per keyword to avoid NLP stuffing penalty)
    const enWords = LISTINGS['en-US'].fullDescription.toLowerCase().replace(/[^a-z0-9\s]/g, ' ').split(/\s+/).filter(Boolean);
    const totalWords = enWords.length;
    const targets = ['daily', 'wisdom', 'philosophy', 'quotes', 'verse', 'bible', 'quran', 'gita', 'stoic', 'audio', 'offline', 'books'];
    console.log(`\n=== EN-US NLP KEYWORD DENSITY (${totalWords} words) ===`);
    for (const kw of targets) {
        const count = enWords.filter(w => w === kw || w === kw + 's').length;
        const pct = ((count / totalWords) * 100).toFixed(2);
        console.log(`  ${kw.padEnd(12)} count=${String(count).padEnd(2)} (${pct}%)`);
    }
    return ok;
}

async function main() {
    const args = process.argv.slice(2);
    const doPublish = args.includes('--publish');
    const listingsOnly = args.includes('--listings-only');
    const prodOnly = args.includes('--prod-only');

    const valid = validateAllListings();
    if (!valid) {
        console.error('\nERROR: One or more listings exceed Google Play character limits! Fix before publishing.');
        process.exit(1);
    }
    if (!doPublish) {
        console.log('\nValidation passed! Pass --publish to push to Google Play.');
        return;
    }

    const sa = JSON.parse(fs.readFileSync(KEY_PATH, 'utf8'));
    const token = await getAccessToken(sa);
    const headers = { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' };
    const base = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE_NAME}`;

    console.log('\nOpening Google Play edit...');
    const editRes = await fetch(`${base}/edits`, { method: 'POST', headers, body: '{}' });
    const edit = await editRes.json();
    if (!editRes.ok || !edit.id) {
        throw new Error(`Could not open edit (${editRes.status}): ${JSON.stringify(edit)}`);
    }

    try {
        if (!prodOnly) {
            const detRes = await fetch(`${base}/edits/${edit.id}/details`, {
                method: 'PUT',
                headers,
                body: JSON.stringify({
                    defaultLanguage: 'en-US',
                    contactEmail: 'versefeed.support@gmail.com',
                    contactWebsite: 'https://utshow327.github.io/verse-feed/'
                })
            });
            const detBody = await detRes.text();
            if (!detRes.ok) {
                throw new Error(`Details PUT failed (${detRes.status}): ${detBody}`);
            }
            console.log('  Updated app details contactWebsite -> https://utshow327.github.io/verse-feed/');

            for (const [lang, item] of Object.entries(LISTINGS)) {
                const payload = {
                    language: lang,
                    title: item.title,
                    shortDescription: item.shortDescription,
                    fullDescription: item.fullDescription
                };
                const r = await fetch(`${base}/edits/${edit.id}/listings/${encodeURIComponent(lang)}`, {
                    method: 'PUT',
                    headers,
                    body: JSON.stringify(payload)
                });
                const body = await r.text();
                if (!r.ok) {
                    throw new Error(`Listing PUT failed for ${lang} (${r.status}): ${body}`);
                }
                console.log(`  Updated listing [${lang}] -> "${item.title}"`);
            }
        }

        if (!listingsOnly) {
            console.log(`\nPromoting versionCode ${PROMOTE_VERSION_CODE} to Production track...`);
            const trackPayload = {
                track: 'production',
                releases: [{
                    name: '3.9.218',
                    versionCodes: [PROMOTE_VERSION_CODE],
                    status: 'completed',
                    releaseNotes: PROD_RELEASE_NOTES
                }]
            };
            const tr = await fetch(`${base}/edits/${edit.id}/tracks/production`, {
                method: 'PUT',
                headers,
                body: JSON.stringify(trackPayload)
            });
            const trBody = await tr.text();
            if (!tr.ok) {
                throw new Error(`Production track PUT failed (${tr.status}): ${trBody}`);
            }
            console.log(`  Assigned versionCode ${PROMOTE_VERSION_CODE} to track [production] (completed)`);
        }

        console.log('\nValidating edit with Google Play...');
        const valRes = await fetch(`${base}/edits/${edit.id}:validate`, { method: 'POST', headers, body: '{}' });
        const valBody = await valRes.text();
        if (!valRes.ok) {
            throw new Error(`Edit validation failed (${valRes.status}): ${valBody}`);
        }
        console.log('  Google Play validation passed!');

        console.log('\nCommitting edit to Google Play Production...');
        const comRes = await fetch(`${base}/edits/${edit.id}:commit`, { method: 'POST', headers, body: '{}' });
        const comBody = await comRes.text();
        if (!comRes.ok) {
            throw new Error(`Edit commit failed (${comRes.status}): ${comBody}`);
        }
        const totalLangs = Object.keys(LISTINGS).length;
        console.log(`\nSUCCESS! ${prodOnly ? '' : `All ${totalLangs} ASO listings + contactWebsite`}${(!prodOnly && !listingsOnly) ? ' + ' : ''}${listingsOnly ? '' : `v${PROMOTE_VERSION_CODE} (3.9.218) Production release`} committed to Google Play!`);
    } catch (err) {
        await fetch(`${base}/edits/${edit.id}`, { method: 'DELETE', headers }).catch(() => {});
        throw err;
    }
}

main().catch(err => {
    console.error('\nPUBLISH FAILED:', err.message || err);
    process.exit(1);
});
