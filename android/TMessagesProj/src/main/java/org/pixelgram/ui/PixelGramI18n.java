package org.pixelgram.ui;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;

/**
 * Lightweight localization helper for PixelGram UI across CIS and popular languages.
 * Reads Telegram's currently selected app language and falls back cleanly to English.
 */
public final class PixelGramI18n {

    private PixelGramI18n() {
    }

    /** Returns normalized ISO code: ru, en, uk, be, kk, uz, az, de, es, fr, pt, tr. */
    public static String lang() {
        try {
            Locale loc = LocaleController.getInstance().getCurrentLocale();
            String code = loc != null ? loc.getLanguage() : "";
            if (code == null) return "en";
            code = code.toLowerCase(Locale.US);
            if (code.startsWith("ru")) return "ru";
            if (code.startsWith("uk") || code.startsWith("ua")) return "uk";
            if (code.startsWith("be") || code.startsWith("by")) return "be";
            if (code.startsWith("kk") || code.startsWith("kz")) return "kk";
            if (code.startsWith("uz")) return "uz";
            if (code.startsWith("az")) return "az";
            if (code.startsWith("de")) return "de";
            if (code.startsWith("es")) return "es";
            if (code.startsWith("fr")) return "fr";
            if (code.startsWith("pt")) return "pt";
            if (code.startsWith("tr")) return "tr";
            return "en";
        } catch (Throwable ignored) {
            return "en";
        }
    }

    /** Picks string matching active language. Order: ru, en, uk, be, kk, uz, az, de, es, fr, pt, tr. */
    public static String t(String key) {
        String l = lang();
        switch (key) {
            case "back":
                return pick(l, "Назад", "Back", "Назад", "Назад", "Артқа", "Orqaga", "Geri", "Zurück", "Atrás", "Retour", "Voltar", "Geri");
            case "cancel":
                return pick(l, "Отмена", "Cancel", "Скасувати", "Адмяніць", "Бас тарту", "Bekor qilish", "Ləğv et", "Abbrechen", "Cancelar", "Annuler", "Cancelar", "İptal");
            case "save":
                return pick(l, "Сохранить", "Save", "Зберегти", "Захаваць", "Сақтау", "Saqlash", "Saxla", "Speichern", "Guardar", "Enregistrer", "Salvar", "Kaydet");
            case "close":
                return pick(l, "Закрыть", "Close", "Закрити", "Закрыць", "Жабу", "Yopish", "Bağla", "Schließen", "Cerrar", "Fermer", "Fechar", "Kapat");
            case "confirm":
                return pick(l, "Подтвердить", "Confirm", "Підтвердити", "Пацвердзіць", "Растау", "Tasdiqlash", "Təsdiqlə", "Bestätigen", "Confirmar", "Confirmer", "Confirmar", "Onayla");
            case "backspace":
                return pick(l, "Стереть", "Backspace", "Стерти", "Сцерці", "Өшіру", "O'chirish", "Sil", "Löschen", "Borrar", "Effacer", "Apagar", "Sil");
            case "use_passcode":
                return pick(l, "Ввести код-пароль", "Use passcode", "Ввести код-пароль", "Увесці код-пароль", "Код-пароль енгізу", "Kod-parol kiritish", "Kod daxil et", "Passcode eingeben", "Usar código", "Utiliser le code", "Usar código", "Şifre gir");
            case "biometric_prompt_title":
                return pick(l, "Разблокировка чата", "Unlock chat", "Розблокування чату", "Разблакіроўка чата", "Чатты ашу", "Chatni ochish", "Çatı aç", "Chat entsperren", "Desbloquear chat", "Déverrouiller le chat", "Desbloquear conversa", "Sohbet kilidini aç");
            case "biometric_prompt_sub":
                return pick(l, "Подтвердите личность", "Verify your identity", "Підтвердьте особу", "Пацвердзіце асобу", "Жеке басыңызды растаңыз", "Shaxsingizni tasdiqlang", "Şəxsiyyətinizi təsdiqləyin", "Identität bestätigen", "Confirma tu identidad", "Confirmez votre identité", "Confirme sua identidade", "Kimliğinizi doğrulayın");
            case "locked_chat":
                return pick(l, "Заблокированный чат", "Locked chat", "Заблокований чат", "Заблакіраваны чат", "Құлыпталған чат", "Qulflangan chat", "Kilidlənmiş çat", "Gesperrter Chat", "Chat bloqueado", "Discussion verrouillée", "Conversa bloqueada", "Kilitli sohbet");
            case "enter_passcode":
                return pick(l, "Введите код-пароль", "Enter passcode", "Введіть код-пароль", "Увядзіце код-пароль", "Код-парольді енгізіңіз", "Kod-parolni kiriting", "Kodu daxil edin", "Passcode eingeben", "Introduce el código", "Entrez le code", "Digite o código", "Şifreyi girin");
            case "enter_password":
                return pick(l, "Введите пароль", "Enter password", "Введіть пароль", "Увядзіце пароль", "Құпия сөзді енгізіңіз", "Parolni kiriting", "Şifrəni daxil edin", "Passwort eingeben", "Introduce la contraseña", "Entrez le mot de passe", "Digite a senha", "Parolayı girin");
            case "create_passcode":
                return pick(l, "Придумайте код-пароль", "Create passcode", "Придумайте код-пароль", "Прыдумайце код-пароль", "Код-пароль ойлап табыңыз", "Kod-parol yarating", "Kod yaradın", "Passcode erstellen", "Crea un código", "Créer un code", "Criar código", "Şifre oluştur");
            case "create_password":
                return pick(l, "Придумайте пароль", "Create password", "Придумайте пароль", "Прыдумайце пароль", "Құпия сөз ойлап табыңыз", "Parol yarating", "Şifrə yaradın", "Passwort erstellen", "Crea una contraseña", "Créer un mot de passe", "Criar senha", "Parola oluştur");
            case "repeat_passcode":
                return pick(l, "Повторите код-пароль", "Re-enter passcode", "Повторіть код-пароль", "Паўтарыце код-пароль", "Код-парольді қайталаңыз", "Kod-parolni takrorlang", "Kodu təkrarlayın", "Passcode wiederholen", "Repite el código", "Répétez le code", "Repita o código", "Şifreyi tekrar girin");
            case "repeat_password":
                return pick(l, "Повторите пароль", "Re-enter password", "Повторіть пароль", "Паўтарыце пароль", "Құпия сөзді қайталаңыз", "Parolni takrorlang", "Şifrəni təkrarlayın", "Passwort wiederholen", "Repite la contraseña", "Répétez le mot de passe", "Repita a senha", "Parolayı tekrar girin");
            case "sub_pin4":
                return pick(l, "PIN: 4 цифры", "PIN: 4 digits", "PIN: 4 цифри", "PIN: 4 лічбы", "PIN: 4 сан", "PIN: 4 raqam", "PIN: 4 rəqəm", "PIN: 4 Ziffern", "PIN: 4 dígitos", "PIN : 4 chiffres", "PIN: 4 dígitos", "PIN: 4 hane");
            case "sub_pin6":
                return pick(l, "PIN: 6 цифр", "PIN: 6 digits", "PIN: 6 цифр", "PIN: 6 лічбаў", "PIN: 6 сан", "PIN: 6 raqam", "PIN: 6 rəqəm", "PIN: 6 Ziffern", "PIN: 6 dígitos", "PIN : 6 chiffres", "PIN: 6 dígitos", "PIN: 6 hane");
            case "sub_password":
                return pick(l, "Буквы, цифры, спецзнаки (от 4 символов)", "Letters, digits, symbols (min 4)", "Літери, цифри, спецсимволи (від 4)", "Літары, лічбы, спецзнакі (ад 4)", "Әріптер, сандар, таңбалар (кемі 4)", "Harflar, raqamlar, belgilar (kamida 4)", "Hərflər, rəqəmlər, simvollar (min 4)", "Buchstaben, Ziffern, Zeichen (min. 4)", "Letras, números, símbolos (mín. 4)", "Lettres, chiffres, symboles (min 4)", "Letras, números, símbolos (mín. 4)", "Harf, rakam, sembol (en az 4)");
            case "repeat_same":
                return pick(l, "Введите значение ещё раз", "Enter it once more", "Введіть значення ще раз", "Увядзіце значэнне яшчэ раз", "Қайта енгізіңіз", "Yana bir bor kiriting", "Təkrar daxil edin", "Bitte erneut eingeben", "Introdúcelo de nuevo", "Saisissez-le à nouveau", "Digite novamente", "Tekrar girin");
            case "wrong_passcode":
                return pick(l, "Неверный код-пароль", "Wrong passcode", "Невірний код-пароль", "Няправільны код-пароль", "Қате код-пароль", "Noto'g'ri kod-parol", "Yanlış kod", "Falscher Passcode", "Código incorrecto", "Code incorrect", "Código incorreto", "Hatalı şifre");
            case "passcodes_mismatch":
                return pick(l, "Пароли не совпадают", "Passcodes do not match", "Паролі не збігаються", "Паролі не супадаюць", "Құпия сөздер сәйкес келмейді", "Parollar mos kelmadi", "Şifrələr uyğun gəlmir", "Eingaben stimmen nicht überein", "No coinciden", "Les codes ne correspondent pas", "Os códigos não coincidem", "Şifreler eşleşmiyor");
            case "password_too_short":
                return pick(l, "Минимум 4 символа", "At least 4 characters", "Мінімум 4 символи", "Мінімум 4 сімвалы", "Кемінде 4 таңба", "Kamida 4 belgi", "Ən azı 4 simvol", "Mindestens 4 Zeichen", "Mínimo 4 caracteres", "Au moins 4 caractères", "Mínimo 4 caracteres", "En az 4 karakter");
            case "choose_lock_type":
                return pick(l, "Тип пароля для чатов", "Chat lock passcode type", "Тип пароля для чатів", "Тып пароля для чатаў", "Чат паролінің түрі", "Chat paroli turi", "Çat şifrə növü", "Passcode-Typ", "Tipo de contraseña", "Type de code", "Tipo de senha", "Şifre türü");
            case "type_pin4":
                return pick(l, "PIN-код (4 цифры)", "PIN (4 digits)", "PIN-код (4 цифри)", "PIN-код (4 лічбы)", "PIN-код (4 сан)", "PIN-kod (4 raqam)", "PIN (4 rəqəm)", "PIN (4 Ziffern)", "PIN (4 dígitos)", "PIN (4 chiffres)", "PIN (4 dígitos)", "PIN (4 hane)");
            case "type_pin6":
                return pick(l, "PIN-код (6 цифр)", "PIN (6 digits)", "PIN-код (6 цифр)", "PIN-код (6 лічбаў)", "PIN-код (6 сан)", "PIN-kod (6 raqam)", "PIN (6 rəqəm)", "PIN (6 Ziffern)", "PIN (6 dígitos)", "PIN (6 chiffres)", "PIN (6 dígitos)", "PIN (6 hane)");
            case "type_password":
                return pick(l, "Пароль (буквы, цифры, спецзнаки)", "Password (letters, digits, symbols)", "Пароль (літери, цифри, спецсимволи)", "Пароль (літары, лічбы, спецзнакі)", "Құпия сөз (әріп, сан, таңба)", "Parol (harf, raqam, belgi)", "Şifrə (hərf, rəqəm, simvol)", "Passwort (Buchstaben, Ziffern, Zeichen)", "Contraseña (letras, números, símbolos)", "Mot de passe (lettres, chiffres, symboles)", "Senha (letras, números, símbolos)", "Parola (harf, rakam, sembol)");
            case "lock_chat_action":
                return pick(l, "Заблокировать чат", "Lock chat", "Заблокувати чат", "Заблакіраваць чат", "Чатты құлыптау", "Chatni qulflash", "Çatı kilidlə", "Chat sperren", "Bloquear chat", "Verrouiller", "Bloquear conversa", "Sohbeti kilitle");
            case "unlock_chat_action":
                return pick(l, "Снять блокировку", "Unlock chat", "Зняти блокування", "Зняць блакіроўку", "Құлыпты ашу", "Qulfni ochish", "Kilidi aç", "Sperre aufheben", "Desbloquear chat", "Déverrouiller", "Desbloquear", "Kilidi kaldır");
            case "chat_locked_toast":
                return pick(l, "Чат заблокирован", "Chat locked", "Чат заблоковано", "Чат заблакіраваны", "Чат құлыпталды", "Chat qulflandi", "Çat kilidləndi", "Chat gesperrt", "Chat bloqueado", "Discussion verrouillée", "Conversa bloqueada", "Sohbet kilitlendi");
            case "chat_unlocked_toast":
                return pick(l, "Блокировка снята", "Chat unlocked", "Блокування знято", "Блакіроўка знята", "Құлып ашылды", "Qulf ochildi", "Kilid açıldı", "Sperre aufgehoben", "Chat desbloqueado", "Discussion déverrouillée", "Conversa desbloqueada", "Kilit kaldırıldı");
            case "pin_set_hint":
                return pick(l, "Код задан. Откройте чат → ⋮ → «Заблокировать чат»", "Passcode set. Open any chat → ⋮ → \"Lock chat\"", "Код задано. Відкрийте чат → ⋮ → «Заблокувати чат»", "Код зададзены. Адкрыйце чат → ⋮ → «Заблакіраваць чат»", "Код орнатылды. Чатты ашыңыз → ⋮ → «Чатты құлыптау»", "Kod o'rnatildi. Chatni oching → ⋮ → «Chatni qulflash»", "Kod təyin edildi. Çatı açın → ⋮ → «Çatı kilidlə»", "Code gesetzt. Chat öffnen → ⋮ → „Chat sperren“", "Código guardado. Abre un chat → ⋮ → \"Bloquear chat\"", "Code défini. Ouvrez un chat → ⋮ → « Verrouiller »", "Código definido. Abra a conversa → ⋮ → \"Bloquear\"", "Şifre ayarlandı. Sohbeti aç → ⋮ → \"Sohbeti kilitle\"");
            case "chat_lock_title":
                return pick(l, "Блокировка чатов паролем", "Chat lock passcode", "Блокування чатів паролем", "Блакіроўка чатаў паролем", "Чаттарды парольмен құлыптау", "Chatlarni parol bilan qulflash", "Çatların şifrə ilə kilidi", "Chat-Sperre per Passcode", "Bloqueo de chats", "Verrouillage des chats", "Bloqueio de conversas", "Sohbet kilidi");
            case "chat_lock_desc":
                return pick(l,
                        "Отдельный код-пароль (PIN 4 / 6 цифр или пароль с буквами и спецзнаками) и биометрия (отпечаток, Face ID, Pixel Face Unlock Class 3) для выбранных чатов — не зависит от общего пароля Telegram. Хранится локально (salted SHA-256), не попадает в экспорт пресетов.",
                        "Independent passcode (4/6-digit PIN or alphanumeric password) plus biometrics (fingerprint, Face ID, Pixel Class 3 Face Unlock) for individual chats. Stored locally as salted SHA-256 and excluded from preset exports.",
                        "Окремий код-пароль (PIN 4 / 6 цифр або пароль з літерами і спецсимволами) та біометрія (відбиток, Face Unlock Class 3) для вибраних чатів. Незалежний від пароля Telegram, зберігається локально (salted SHA-256).",
                        "Асобны код-пароль (PIN 4 / 6 лічбаў або пароль з літарамі і спецзнакамі) і біяметрыя (адбітак, Face Unlock Class 3) для асобных чатаў. Захоўваецца лакальна (salted SHA-256).",
                        "Жеке чаттарға арналған код-пароль (PIN 4 / 6 сан немесе толық пароль) және биометрия (саусақ ізі, Face Unlock Class 3). Жергілікті сақталады (salted SHA-256).",
                        "Alohida chatlar uchun kod-parol (PIN 4 / 6 raqam yoki to'liq parol) va biometriya (barmoq izi, Face Unlock Class 3). Mahalliy saqlanadi (salted SHA-256).",
                        "Seçilmiş çatlar üçün ayrıca kod (PIN 4 / 6 rəqəm və ya şifrə) və biometriya (barmaq izi, Face Unlock Class 3). Yalnız yerli saxlanılır (salted SHA-256).",
                        "Eigener Passcode (4/6-stellige PIN oder Passwort) plus Biometrie (Fingerabdruck, Pixel Class 3 Face Unlock) für einzelne Chats. Lokal als salted SHA-256 gespeichert.",
                        "Código independiente (PIN de 4/6 dígitos o contraseña) y biometría (huella, Face Unlock Class 3) para chats individuales. Guardado localmente (SHA-256 con sal).",
                        "Code indépendant (PIN 4/6 chiffres ou mot de passe) et biométrie (empreinte, Face Unlock Class 3) pour chaque discussion. Stocké localement (SHA-256 salé).",
                        "Código independente (PIN de 4/6 dígitos ou senha) e biometria (digital, Face Unlock Class 3) para conversas individuais. Salvo localmente (SHA-256).",
                        "Seçili sohbetler için bağımsız şifre (4/6 haneli PIN veya parola) ve biyometri (parmak izi, Face Unlock Class 3). Yerel olarak saklanır (salted SHA-256).");
            case "change_pin_type":
                return pick(l, "Изменить пароль или тип (4 / 6 / пароль)", "Change passcode or type (4 / 6 / password)", "Змінити пароль або тип (4 / 6 / пароль)", "Змяніць пароль або тып (4 / 6 / пароль)", "Парольді немесе түрін өзгерту", "Parol yoki turni o'zgartirish", "Şifrə və ya növü dəyiş", "Passcode oder Typ ändern", "Cambiar código o tipo", "Changer le code ou le type", "Alterar código ou tipo", "Şifre veya türü değiştir");
            case "biometric_on":
                return pick(l, "Биометрия (отпечаток / Face): ВКЛ", "Biometrics (fingerprint / Face): ON", "Біометрія (відбиток / Face): УВІМК", "Біяметрыя (адбітак / Face): УКЛ", "Биометрия: ҚОСУЛЫ", "Biometriya: YONIQ", "Biometriya: AÇIQ", "Biometrie: AN", "Biometría: ACTIVADA", "Biométrie : ACTIVÉE", "Biometria: ATIVADA", "Biyometri: AÇIK");
            case "biometric_off":
                return pick(l, "Биометрия (отпечаток / Face): ВЫКЛ", "Biometrics (fingerprint / Face): OFF", "Біометрія (відбиток / Face): ВИМК", "Біяметрыя (адбітак / Face): ВЫКЛ", "Биометрия: ӨШІРУЛІ", "Biometriya: O'CHIQ", "Biometriya: QAPALI", "Biometrie: AUS", "Biometría: DESACTIVADA", "Biométrie : DÉSACTIVÉE", "Biometria: DESATIVADA", "Biyometri: KAPALI");
            case "bio_class3":
                return pick(l, "Класс биометрии: Class 3 (строгая — отпечаток / Pixel 8+ Face)", "Biometric class: Class 3 (strong — fingerprint / Pixel 8+ Face)", "Клас біометрії: Class 3 (сувора)", "Клас біяметрыі: Class 3 (строгая)", "Биометрия класы: Class 3 (қатаң)", "Biometriya sinfi: Class 3 (kuchli)", "Biometriya sinfi: Class 3 (güclü)", "Biometrieklasse: Class 3 (stark)", "Clase biométrica: Class 3 (estricta)", "Classe biométrique : Class 3 (forte)", "Classe biométrica: Class 3 (forte)", "Biyometri sınıfı: Class 3 (güçlü)");
            case "bio_class2":
                return pick(l, "Класс биометрии: Class 2 (обычная — любой Face / отпечаток)", "Biometric class: Class 2 (weak — any Face / fingerprint)", "Клас біометрії: Class 2 (звичайна)", "Клас біяметрыі: Class 2 (звычайная)", "Биометрия класы: Class 2 (қалыпты)", "Biometriya sinfi: Class 2 (oddiy)", "Biometriya sinfi: Class 2 (adi)", "Biometrieklasse: Class 2 (schwach)", "Clase biométrica: Class 2 (estándar)", "Classe biométrique : Class 2 (standard)", "Classe biométrica: Class 2 (padrão)", "Biyometri sınıfı: Class 2 (standart)");
            case "relock_all":
                return pick(l, "Снова закрыть открытые чаты", "Re-lock open chats", "Знову закрити відкриті чати", "Зноў закрыць адкрытыя чаты", "Ашық чаттарды қайта жабу", "Ochiq chatlarni qayta yopish", "Açıq çatları yenidən bağla", "Offene Chats sperren", "Volver a bloquear chats", "Reverrouiller les chats", "Bloquear novamente", "Açık sohbetleri kilitle");
            case "remove_all_locks":
                return pick(l, "Снять все блокировки и удалить пароль", "Unlock all chats and remove passcode", "Зняти всі блокування і видалити пароль", "Зняць усе блакіроўкі і выдаліць пароль", "Барлық құлыптарды алу", "Barcha qulflarni olib tashlash", "Bütün kilidləri sil", "Alle Sperren entfernen", "Quitar todos los bloqueos", "Supprimer tous les verrous", "Remover todos os bloqueios", "Tüm kilitleri kaldır");
            case "header_title_row":
                return pick(l, "Заголовок в списке чатов", "Chat list title", "Заголовок у списку чатів", "Загаловак у спісе чатаў", "Чат тізімінің атауы", "Chatlar ro'yxati sarlavhasi", "Çat siyahısı başlığı", "Titel der Chatliste", "Título de la lista", "Titre des discussions", "Título das conversas", "Sohbet listesi başlığı");
            case "header_title_desc":
                return pick(l,
                        "Заменяет стандартную надпись Telegram в шапке списка чатов на PixelGram, ваше имя, @username или любой свой текст.",
                        "Replaces the Telegram wordmark in the chat list header with PixelGram, your name, @username, or custom text.",
                        "Замінює стандартний напис Telegram у шапці списку чатів на PixelGram, ваше ім'я, @username або власний текст.",
                        "Замяняе стандартны надпіс Telegram у шапцы спіса чатаў на PixelGram, ваша імя, @username або свой тэкст.",
                        "Чат тізіміндегі Telegram жазуын PixelGram, есіміңіз, @username немесе өз мәтініңізге ауыстырады.",
                        "Chatlar ro'yxatidagi Telegram yozuvini PixelGram, ismingiz, @username yoki o'z matningizga almashtiradi.",
                        "Çat siyahısındakı Telegram yazısını PixelGram, adınız, @username və ya öz mətninizlə əvəz edir.",
                        "Ersetzt den Telegram-Schriftzug durch PixelGram, deinen Namen, @username oder eigenen Text.",
                        "Reemplaza Telegram en la cabecera por PixelGram, tu nombre, @username o texto personalizado.",
                        "Remplace Telegram dans l'en-tête par PixelGram, votre nom, @username ou texte libre.",
                        "Substitui Telegram no cabeçalho por PixelGram, seu nome, @username ou texto próprio.",
                        "Başlıktaki Telegram yazısını PixelGram, adınız, @username veya özel metinle değiştirir.");
            case "menu_list_title":
                return pick(l, "Меню трёх точек (список чатов)", "Chat list 3-dot menu", "Меню трьох крапок (список чатів)", "Меню трох кропак (спіс чатаў)", "Үш нүкте мәзірі (чат тізімі)", "Uch nuqta menyusi (chatlar ro'yxati)", "Üç nöqtə menyusu (çat siyahısı)", "3-Punkte-Menü (Chatliste)", "Menú de 3 puntos (lista)", "Menu 3 points (liste)", "Menu 3 pontos (lista)", "Üç nokta menüsü (liste)");
            case "menu_list_desc":
                return pick(l,
                        "Выбирает, какие пункты показывать в меню ⋮ на главном экране списка чатов.",
                        "Choose which items appear in the ⋮ menu on the main chat list screen.",
                        "Обирає, які пункти показувати в меню ⋮ на головному екрані списку чатів.",
                        "Выбірае, якія пункты паказваць у меню ⋮ на галоўным экране спіса чатаў.",
                        "Негізгі чат тізіміндегі ⋮ мәзірінде көрсетілетін тармақтарды таңдаңыз.",
                        "Asosiy chatlar ro'yxatidagi ⋮ menyusida ko'rinadigan bandlarni tanlang.",
                        "Əsas çat siyahısındakı ⋮ menyusunda görünəcək bəndləri seçin.",
                        "Wählt aus, welche Einträge im ⋮-Menü der Chatliste erscheinen.",
                        "Elige qué opciones aparecen en el menú ⋮ de la lista de chats.",
                        "Choisissez les éléments affichés dans le menu ⋮ de la liste des discussions.",
                        "Escolha quais itens aparecem no menu ⋮ da lista de conversas.",
                        "Ana sohbet listesindeki ⋮ menüsünde görünecek öğeleri seçin.");
            case "menu_chat_title":
                return pick(l, "Меню трёх точек (чат)", "In-chat 3-dot menu", "Меню трьох крапок (чат)", "Меню трох кропак (чат)", "Үш нүкте мәзірі (чат)", "Uch nuqta menyusi (chat)", "Üç nöqtə menyusu (çat)", "3-Punkte-Menü (Chat)", "Menú de 3 puntos (chat)", "Menu 3 points (chat)", "Menu 3 pontos (conversa)", "Üç nokta menüsü (sohbet)");
            case "menu_chat_desc":
                return pick(l,
                        "Выбирает, какие пункты показывать в меню ⋮ внутри открытого чата (уведомления, звонки, поиск, удалёнки, экспорт, блокировка PIN, перевод, обои, очистка и удаление).",
                        "Choose which items appear in the ⋮ menu inside an open chat (mute, calls, search, deleted, export, PIN lock, translate, colors, clear, delete).",
                        "Обирає, які пункти показувати в меню ⋮ всередині відкритого чату.",
                        "Выбірае, якія пункты паказваць у меню ⋮ унутры адкрытага чата.",
                        "Ашық чат ішіндегі ⋮ мәзірінде көрсетілетін тармақтарды таңдаңыз.",
                        "Ochiq chat ichidagi ⋮ menyusida ko'rinadigan bandlarni tanlang.",
                        "Açıq çat daxilindəki ⋮ menyusunda görünəcək bəndləri seçin.",
                        "Wählt aus, welche Einträge im ⋮-Menü innerhalb eines Chats erscheinen.",
                        "Elige qué opciones aparecen en el menú ⋮ dentro de un chat abierto.",
                        "Choisissez les éléments affichés dans le menu ⋮ d'une discussion ouverte.",
                        "Escolha quais itens aparecem no menu ⋮ dentro de uma conversa.",
                        "Açık sohbet içindeki ⋮ menüsünde görünecek öğeleri seçin.");
            case "lock_settings_action":
                return pick(l, "Настройка блокировки", "Lock settings", "Налаштування блокування", "Налада блакіроўкі", "Құлып баптаулары", "Qulf sozlamalari", "Kilid ayarları", "Sperreinstellungen", "Ajustes de bloqueo", "Paramètres de verrouillage", "Configurações de bloqueio", "Kilit ayarları");
            case "lock_this_chat_hdr":
                return pick(l, "Этот чат", "This chat", "Цей чат", "Гэты чат", "Бұл чат", "Bu chat", "Bu çat", "Dieser Chat", "Este chat", "Cette discussion", "Esta conversa", "Bu sohbet");
            case "bio_header":
                return pick(l, "Биометрия", "Biometrics", "Біометрія", "Біяметрыя", "Биометрия", "Biometriya", "Biometriya", "Biometrie", "Biometría", "Biométrie", "Biometria", "Biyometri");
            case "bio_enable_label":
                return pick(l, "Вход по отпечатку / Face ID", "Unlock with fingerprint / Face", "Вхід за відбитком / Face ID", "Уваход па адбітку / Face ID", "Саусақ ізі / Face ID арқылы кіру", "Barmoq izi / Face ID orqali kirish", "Barmaq izi / Face ID ilə giriş", "Per Fingerabdruck / Face entsperren", "Desbloquear con huella / Face", "Déverrouiller par biométrie", "Desbloquear com digital / Face", "Parmak izi / Face ile aç");
            case "bio_class_title":
                return pick(l, "Класс биометрии", "Biometric class", "Клас біометрії", "Клас біяметрыі", "Биометрия класы", "Biometriya sinfi", "Biometriya sinfi", "Biometrieklasse", "Clase biométrica", "Classe biométrique", "Classe biométrica", "Biyometri sınıfı");
            case "timer_header":
                return pick(l, "Таймер и пароль", "Timer & Passcode", "Таймер і пароль", "Таймер і пароль", "Таймер және пароль", "Taymer va parol", "Taymer və şifrə", "Timer & Passcode", "Temporizador y código", "Minuteur et code", "Temporizador e código", "Zamanlayıcı ve şifre");
            case "pass_short":
                return pick(l, "Пароль", "Password", "Пароль", "Пароль", "Құпия сөз", "Parol", "Şifrə", "Passwort", "Contraseña", "Mot de passe", "Senha", "Parola");
            case "pin_updated_toast":
                return pick(l, "Пароль обновлён", "Passcode updated", "Пароль оновлено", "Пароль абноўлены", "Пароль жаңартылды", "Parol yangilandi", "Şifrə yeniləndi", "Passcode aktualisiert", "Código actualizado", "Code mis à jour", "Código atualizado", "Şifre güncellendi");
            case "all_relocked_toast":
                return pick(l, "Открытые чаты заблокированы", "Open chats re-locked", "Відкриті чати заблоковано", "Адкрытыя чаты заблакіраваныя", "Ашық чаттар қайта құлыпталды", "Ochiq chatlar qulflandi", "Açıq çatlar kilidləndi", "Offene Chats gesperrt", "Chats bloqueados", "Discussions reverrouillées", "Conversas bloqueadas", "Açık sohbetler kilitlendi");
            case "autolock_label":
                return pick(l, "Автоблокировка", "Auto-lock", "Автоблокування", "Аўтаблакіроўка", "Автоқұлып", "Avtoqulflash", "Avtokilid", "Automatisch sperren", "Autobloqueo", "Verrouillage auto", "Bloqueio automático", "Otomatik kilitle");
            case "lock_on_bg_label":
                return pick(l, "Блокировать при сворачивании", "Lock on minimize", "Блокувати при згортанні", "Блакіраваць пры згортванні", "Жапқанда құлыптау", "Yig'ilganda qulflash", "Arxa planda kilidlə", "Beim Minimieren sperren", "Bloquear al minimizar", "Verrouiller en arrière-plan", "Bloquear ao minimizar", "Küçültünce kilitle");
            case "autolock_timer_title":
                return pick(l, "Таймер блокировки", "Auto-lock timer", "Таймер блокування", "Таймер блакіроўкі", "Құлып таймері", "Qulf taymeri", "Kilid taymeri", "Sperr-Timer", "Temporizador", "Minuteur", "Temporizador", "Kilit süresi");
            case "autolock_immediate_short":
                return pick(l, "Сразу", "Immediately", "Одразу", "Адразу", "Бірден", "Darhol", "Dərhal", "Sofort", "Inmediato", "Immédiat", "Imediato", "Hemen");
            case "autolock_1m_short":
                return pick(l, "1 мин", "1 min", "1 хв", "1 хв", "1 мин", "1 daq", "1 dəq", "1 Min.", "1 min", "1 min", "1 min", "1 dk");
            case "autolock_5m_short":
                return pick(l, "5 мин", "5 min", "5 хв", "5 хв", "5 мин", "5 daq", "5 dəq", "5 Min.", "5 min", "5 min", "5 min", "5 dk");
            case "autolock_15m_short":
                return pick(l, "15 мин", "15 min", "15 хв", "15 хв", "15 мин", "15 daq", "15 dəq", "15 Min.", "15 min", "15 min", "15 min", "15 dk");
            case "autolock_1h_short":
                return pick(l, "1 час", "1 hour", "1 год", "1 гадз", "1 сағ", "1 soat", "1 saat", "1 Std.", "1 h", "1 h", "1 h", "1 sa");
            case "change_pin_short":
                return pick(l, "Изменить пароль", "Change passcode", "Змінити пароль", "Змяніць пароль", "Парольді өзгерту", "Parolni o'zgartirish", "Şifrəni dəyiş", "Passcode ändern", "Cambiar código", "Changer le code", "Alterar código", "Şifreyi değiştir");
            case "short_theme":
                return pick(l, "Тема", "Theme", "Тема", "Тэма", "Тақырып", "Mavzu", "Tema", "Design", "Tema", "Thème", "Tema", "Tema");
            case "short_mute":
                return pick(l, "Звук", "Mute", "Звук", "Гук", "Дыбыс", "Ovoz", "Səs", "Stumm", "Silenciar", "Son", "Silenciar", "Sessiz");
            case "short_call":
                return pick(l, "Звонок", "Call", "Дзвінок", "Званок", "Қоңырау", "Qo'ng'iroq", "Zəng", "Anruf", "Llamar", "Appel", "Ligar", "Ara");
            case "short_search":
                return pick(l, "Поиск", "Search", "Пошук", "Пошук", "Іздеу", "Qidiruv", "Axtarış", "Suche", "Buscar", "Chercher", "Buscar", "Ara");
            case "short_deleted":
                return pick(l, "Удалёнки", "Deleted", "Видалені", "Выдаленыя", "Өшірілген", "O'chirilgan", "Silinmiş", "Gelöscht", "Borrados", "Supprimés", "Apagadas", "Silinenler");
            case "short_export":
                return pick(l, "Экспорт", "Export", "Експорт", "Экспарт", "Экспорт", "Eksport", "İxrac", "Export", "Exportar", "Exporter", "Exportar", "Dışa aktar");
            case "short_lock":
                return pick(l, "Замок", "Lock", "Замок", "Замок", "Құлып", "Qulf", "Kilid", "Sperre", "Bloqueo", "Verrou", "Bloqueio", "Kilit");
            case "autolock_immediate":
                return pick(l, "Сразу при выходе из чата", "Immediately on exit", "Одразу при виході з чату", "Адразу пры выхадзе з чата", "Чаттан шыққанда бірден", "Chatdan chiqishda darhol", "Çatdan çıxdıqda dərhal", "Sofort beim Verlassen", "Al salir del chat", "Dès la sortie du chat", "Imediatamente ao sair", "Sohbetten çıkınca hemen");
            case "autolock_1m":
                return pick(l, "Через 1 минуту", "After 1 minute", "Через 1 хвилину", "Праз 1 хвіліну", "1 минуттан кейін", "1 daqiqadan so'ng", "1 dəqiqə sonra", "Nach 1 Minute", "Tras 1 minuto", "Après 1 minute", "Após 1 minuto", "1 dakika sonra");
            case "autolock_5m":
                return pick(l, "Через 5 минут", "After 5 minutes", "Через 5 хвилин", "Праз 5 хвілін", "5 минуттан кейін", "5 daqiqadan so'ng", "5 dəqiqə sonra", "Nach 5 Minuten", "Tras 5 minutos", "Après 5 minutes", "Após 5 minutos", "5 dakika sonra");
            case "autolock_15m":
                return pick(l, "Через 15 минут", "After 15 minutes", "Через 15 хвилин", "Праз 15 хвілін", "15 минуттан кейін", "15 daqiqadan so'ng", "15 dəqiqə sonra", "Nach 15 Minuten", "Tras 15 minutos", "Après 15 minutes", "Após 15 minutos", "15 dakika sonra");
            case "autolock_1h":
                return pick(l, "Через 1 час", "After 1 hour", "Через 1 годину", "Праз 1 гадзіну", "1 сағаттан кейін", "1 soatdan so'ng", "1 saat sonra", "Nach 1 Stunde", "Tras 1 hora", "Après 1 heure", "Após 1 hora", "1 saat sonra");
            case "autolock_background":
                return pick(l, "При сворачивании приложения", "When app goes to background", "При згортанні застосунку", "Пры згортванні праграмы", "Қолданбаны жапқанда", "Ilova yig'ilganda", "Tətbiq arxa plana keçdikdə", "Im Hintergrund", "Al minimizar la app", "En arrière-plan", "Em segundo plano", "Arka plana geçince");
            case "before":
                return pick(l, "До", "Before", "До", "Да", "Бұрын", "Oldin", "Əvvəl", "Vorher", "Antes", "Avant", "Antes", "Önce");
            case "after":
                return pick(l, "После", "After", "Після", "Пасля", "Кейін", "Keyin", "Sonra", "Nachher", "Después", "Après", "Depois", "Sonra");
            case "ctx_chat_list":
                return pick(l, "Список чатов", "Chat list", "Список чатів", "Спіс чатаў", "Чат тізімі", "Chatlar ro'yxati", "Çat siyahısı", "Chatliste", "Lista de chats", "Liste", "Conversas", "Sohbet listesi");
            case "ctx_chat":
                return pick(l, "Внутри чата", "Inside chat", "Усередині чату", "Унутры чата", "Чат ішінде", "Chat ichida", "Çat daxilində", "Im Chat", "Dentro del chat", "Dans le chat", "No chat", "Sohbet içinde");
            case "ctx_folders":
                return pick(l, "Папки / вкладки", "Folders / tabs", "Папки / вкладки", "Тэчкі / укладкі", "Қалталар / беттер", "Jildlar / varaqlar", "Qovluqlar", "Ordner / Tabs", "Carpetas", "Dossiers", "Pastas", "Klasörler");
            case "ctx_settings":
                return pick(l, "Настройки", "Settings", "Налаштування", "Налады", "Баптаулар", "Sozlamalar", "Ayarlar", "Einstellungen", "Ajustes", "Paramètres", "Ajustes", "Ayarlar");
            case "ctx_profile":
                return pick(l, "Профиль", "Profile", "Профіль", "Профіль", "Профиль", "Profil", "Profil", "Profil", "Perfil", "Profil", "Perfil", "Profil");
            case "ctx_media":
                return pick(l, "Медиа / плеер", "Media / player", "Медіа / плеєр", "Медыя / плэер", "Медиа / ойнатқыш", "Media / pleyer", "Media", "Medien", "Multimedia", "Média", "Mídia", "Medya");
            case "ctx_app":
                return pick(l, "Всё приложение", "Whole app", "Весь застосунок", "Уся праграма", "Бүкіл қолданба", "Butun ilova", "Bütün tətbiq", "Ganze App", "Toda la app", "Toute l'app", "Todo o app", "Tüm uygulama");
            case "ctx_files":
                return pick(l, "Файлы / загрузки", "Files / downloads", "Файли / завантаження", "Файлы / загрузкі", "Файлдар", "Fayllar", "Fayllar", "Dateien", "Archivos", "Fichiers", "Arquivos", "Dosyalar");
            case "ctx_links":
                return pick(l, "Ссылки / браузер", "Links / browser", "Посилання / браузер", "Спасылкі / браўзер", "Сілтемелер", "Havolalar", "Keçidlər", "Links / Browser", "Enlaces", "Liens", "Links", "Bağlantılar");
            // PixelGramSettingsActivity hub strings
            case "pg_cat_core":
                return pick(l, "Основные категории", "Core Categories", "Основні категорії", "Асноўныя катэгорыі", "Негізгі санаттар", "Asosiy toifalar", "Əsas kateqoriyalar", "Hauptkategorien", "Categorías principales", "Catégories principales", "Categorias principais", "Ana kategoriler");
            case "pg_cat_tools":
                return pick(l, "Инструменты и защита", "Tools & Security", "Інструменти та захист", "Інструменты і абарона", "Құралдар және қорғаныс", "Asboblar va himoya", "Alətlər və təhlükəsizlik", "Tools & Sicherheit", "Herramientas y seguridad", "Outils et sécurité", "Ferramentas e segurança", "Araçlar ve güvenlik");
            case "pg_custom":
                return pick(l, "Кастом", "Custom", "Кастом", "Кастам", "Дизайн", "Dizayn", "Dizayn", "Design", "Diseño", "Apparence", "Visual", "Görünüm");
            case "pg_proxy":
                return pick(l, "Прокси", "Proxy", "Проксі", "Проксі", "Прокси", "Proksi", "Proksi", "Proxy", "Proxy", "Proxy", "Proxy", "Proxy");
            case "pg_ghost":
                return pick(l, "Призрак", "Ghost Mode", "Привид", "Прывід", "Елес режимі", "Arvoh rejimi", "Kabus rejimi", "Geist-Modus", "Modo fantasma", "Mode fantôme", "Modo fantasma", "Hayalet modu");
            case "pg_spy":
                return pick(l, "Шпион", "Spy Mode", "Шпигун", "Шпіён", "Тыңшы", "Josus", "Casus", "Spion", "Espía", "Espion", "Espião", "Casus");
            case "pg_autoreply":
                return pick(l, "Автоответчик", "Auto-Reply", "Автовідповідач", "Аўтаадказчык", "Автожауап", "Avtojavob", "Avtocavab", "Auto-Antwort", "Autorrespuesta", "Réponse auto", "Resposta auto", "Otomatik yanıt");
            case "pg_plugins":
                return pick(l, "Плагины", "Plugins", "Плагіни", "Плагіны", "Плагиндер", "Plaginlar", "Plaginlər", "Plugins", "Plugins", "Extensions", "Plugins", "Eklentiler");
            case "pg_security":
                return pick(l, "Браузер и защита", "Browser & Security", "Браузер і захист", "Браўзер і абарона", "Браузер және қорғаныс", "Brauzer va himoya", "Brauzer və müdafiə", "Browser & Sicherheit", "Navegador y seguridad", "Navigateur et sécurité", "Navegador e segurança", "Tarayıcı ve güvenlik");
            case "pg_transcribe":
                return pick(l, "Расшифровка входящих ГС", "Transcribe Incoming Voice", "Розшифровка вхідних ГС", "Расшыфроўка ўваходных ГС", "Кіріс дауысты мәтінге айналдыру", "Kiruvchi ovozni matnga aylantirish", "Səsli mesaj mətni", "Sprachnachrichten transkribieren", "Transcribir audios", "Transcrire les vocaux", "Transcrever áudios", "Sesli mesajları yazıya dök");
            case "pg_push":
                return pick(l, "Уведомления / Push", "Notifications & Push", "Сповіщення / Push", "Апавяшчэнні / Push", "Хабарландыру / Push", "Bildirishnomalar / Push", "Bildirişlər / Push", "Benachrichtigungen / Push", "Notificaciones / Push", "Notifications / Push", "Notificações / Push", "Bildirimler / Push");
            case "pg_other":
                return pick(l, "Прочее", "Other", "Інше", "Іншае", "Басқа", "Boshqa", "Digər", "Sonstiges", "Otros", "Autres", "Outros", "Diğer");
            case "pg_other_val":
                return pick(l, "Чаты, камера, звонки", "Chats, camera, calls", "Чати, камера, дзвінки", "Чаты, камера, званкі", "Чаттар, камера, қоңырау", "Chat, kamera, qo'ng'iroq", "Çat, kamera, zəng", "Chats, Kamera, Anrufe", "Chats, cámara, llamadas", "Chats, caméra, appels", "Chats, câmera, chamadas", "Sohbet, kamera, arama");
            case "pg_configs":
                return pick(l, "Конфиги и сброс", "Configs & Reset", "Конфіги та скидання", "Канфігі і скід", "Конфигтер және тастау", "Konfig va tiklash", "Konfiqlər və sıfırlama", "Configs & Reset", "Configuración", "Configs et reset", "Configs e reset", "Ayar dosyaları");
            case "pg_support":
                return pick(l, "Поддержать проект", "Support project", "Підтримати проєкт", "Падтрымаць праект", "Жобаны қолдау", "Loyihani qo'llab-quvvatlash", "Layihəni dəstəklə", "Projekt unterstützen", "Apoyar el proyecto", "Soutenir le projet", "Apoiar o projeto", "Projeyi destekle");
            case "pg_support_val":
                return pick(l, "По желанию", "Optional", "За бажанням", "Па жаданні", "Қалауыңызша", "Ixtiyoriy", "İstəyə görə", "Optional", "Opcional", "Optionnel", "Opcional", "İsteğe bağlı");
            case "pg_on":
                return pick(l, "Вкл", "On", "Увімк", "Укл", "Қосулы", "Yoniq", "Açıq", "An", "Sí", "Activé", "Lig.", "Açık");
            case "pg_off":
                return pick(l, "Выкл", "Off", "Вимк", "Выкл", "Өшірулі", "O'chiq", "Qapalı", "Aus", "No", "Désactivé", "Desl.", "Kapalı");
            case "pg_active_short":
                return pick(l, " акт.", " active", " акт.", " акт.", " белс.", " faol", " aktiv", " aktiv", " activos", " actifs", " ativos", " aktif");
            case "pg_ready_free":
                return pick(l, "Без Premium", "Ready (Free)", "Без Premium", "Без Premium", "Premium-сыз", "Premiumsiz", "Premiumsuz", "Ohne Premium", "Sin Premium", "Sans Premium", "Sem Premium", "Premium'suz");
            case "pg_setup_lang":
                return pick(l, "Скачать язык", "Setup language", "Завантажити мову", "Спампаваць мову", "Тілді жүктеу", "Tilni yuklash", "Dil yüklə", "Sprache laden", "Descargar idioma", "Télécharger la langue", "Baixar idioma", "Dil indir");
            case "pg_vpn_pause":
                return pick(l, "Пауза (VPN)", "Paused (VPN)", "Пауза (VPN)", "Паўза (VPN)", "Үзіліс (VPN)", "Pauza (VPN)", "Fasilə (VPN)", "Pause (VPN)", "Pausa (VPN)", "Pause (VPN)", "Pausa (VPN)", "Duraklatıldı (VPN)");
            case "menu_list_items_0":
                return pick(l, "Дневной / Ночной режим", "Day / Night Mode", "Денний / Нічний режим", "Дзённы / Начны рэжым", "Күндізгі / Түнгі режим", "Kun / Tun rejimi", "Gündüz / Gecə rejimi", "Tag / Nacht-Modus", "Modo día / noche", "Mode jour / nuit", "Modo dia / noite", "Gündüz / Gece modu");
            case "menu_list_items_1":
                return pick(l, "Контакты", "Contacts", "Контакти", "Кантакты", "Контактілер", "Kontaktlar", "Kontaktlar", "Kontakte", "Contactos", "Contacts", "Contatos", "Kişiler");
            case "menu_list_items_2":
                return pick(l, "Звонки", "Calls", "Дзвінки", "Званкі", "Қоңыраулар", "Qo'ng'iroqlar", "Zənglər", "Anrufe", "Llamadas", "Appels", "Chamadas", "Aramalar");
            case "menu_list_items_3":
                return pick(l, "Создать группу", "New Group", "Створити групу", "Стварыць групу", "Топ құру", "Guruh yaratish", "Qrup yarat", "Neue Gruppe", "Nuevo grupo", "Nouveau groupe", "Novo grupo", "Yeni grup");
            case "menu_list_items_4":
                return pick(l, "Избранное", "Saved Messages", "Збережені", "Захаваныя", "Сақталғандар", "Saqlangan xabarlar", "Yadda saxlanılan", "Gespeichert", "Mensajes guardados", "Messages enregistrés", "Mensagens salvas", "Kayıtlı mesajlar");
            case "menu_list_items_6":
                return pick(l, "Призрак (быстрый тумблер)", "Ghost Mode toggle", "Привид (швидкий тумблер)", "Прывід (хуткі тумблер)", "Елес (жылдам қосқыш)", "Arvoh (tezkor)", "Kabus (sürətli)", "Geist-Schalter", "Alternar fantasma", "Basculer fantôme", "Alternar fantasma", "Hayalet anahtarı");
            case "menu_chat_items_0":
                return pick(l, "Уведомления / Без звука", "Mute / Notifications", "Сповіщення / Без звуку", "Апавяшчэнні / Без гуку", "Хабарландыру / Дыбыссыз", "Bildirishnoma / Ovozsiz", "Bildiriş / Səssiz", "Stumm / Benachrichtigungen", "Silenciar / Notificaciones", "Silence / Notifications", "Silenciar / Notificações", "Sessiz / Bildirimler");
            case "menu_chat_items_1":
                return pick(l, "Звонок и видеозвонок", "Call & Video call", "Дзвінок і відеодзвінок", "Званок і відэазванок", "Қоңырау және бейне", "Qo'ng'iroq va video", "Zəng və videozəng", "Anruf & Videoanruf", "Llamada y videollamada", "Appel et vidéo", "Chamada e vídeo", "Arama ve görüntülü");
            case "menu_chat_items_2":
                return pick(l, "Поиск в чате", "Search in chat", "Пошук у чаті", "Пошук у чаце", "Чаттан іздеу", "Chatda qidiruv", "Çatda axtarış", "Im Chat suchen", "Buscar en el chat", "Rechercher", "Buscar na conversa", "Sohbette ara");
            case "menu_chat_items_3":
                return pick(l, "Посмотреть удалёнки", "View deleted messages", "Переглянути видалені", "Паглядзець выдаленыя", "Өшірілгендерді көру", "O'chirilganlarni ko'rish", "Silinmişləri göstər", "Gelöschte anzeigen", "Ver eliminados", "Voir les supprimés", "Ver apagadas", "Silinenleri gör");
            case "menu_chat_items_4":
                return pick(l, "Экспорт чата (HTML)", "Export chat (HTML)", "Експорт чату (HTML)", "Экспарт чата (HTML)", "Чатты экспорттау (HTML)", "Chatni eksport (HTML)", "Çatı ixrac et (HTML)", "Chat exportieren (HTML)", "Exportar chat (HTML)", "Exporter (HTML)", "Exportar (HTML)", "Dışa aktar (HTML)");
            case "menu_chat_items_6":
                return pick(l, "Перевод сообщений", "Translate messages", "Переклад повідомлень", "Пераклад паведамленняў", "Хабарлама аудару", "Tarjima qilish", "Mesaj tərcüməsi", "Übersetzen", "Traducir", "Traduire", "Traduzir", "Çeviri");
            case "menu_chat_items_7":
                return pick(l, "Обои и цвета чата", "Chat wallpaper / colors", "Шпалери та кольори чату", "Шпалеры і колеры чата", "Тұсқағаз бен түстер", "Fon va ranglar", "Divar kağızı və rənglər", "Hintergrund / Farben", "Fondo y colores", "Fond et couleurs", "Papel de parede / cores", "Duvar kağıdı / renkler");
            case "menu_chat_items_8":
                return pick(l, "Очистить историю", "Clear history", "Очистити історію", "Ачысціць гісторыю", "Тарихты тазалау", "Tarixni tozalash", "Tarixçəni sil", "Verlauf leeren", "Limpiar historial", "Effacer l'historique", "Limpar histórico", "Geçmişi temizle");
            case "menu_chat_items_9":
                return pick(l, "Удалить / покинуть чат", "Delete / leave chat", "Видалити / покинути чат", "Выдаліць / пакінуць чат", "Өшіру / чаттан шығу", "O'chirish / chiqish", "Sil / çıx", "Löschen / verlassen", "Eliminar / salir", "Supprimer / quitter", "Excluir / sair", "Sil / ayrıl");
            case "header_title_mode_2":
                return pick(l, "Имя", "Name", "Ім'я", "Імя", "Есімі", "Ism", "Ad", "Name", "Nombre", "Nom", "Nome", "Ad");
            case "header_title_mode_4":
                return pick(l, "Свой текст", "Custom text", "Власний текст", "Свой тэкст", "Өз мәтіні", "O'z matni", "Öz mətniniz", "Eigener Text", "Texto propio", "Texte libre", "Texto próprio", "Özel metin");
            default:
                return key;
        }
    }

    private static String cachedDictLang = null;
    private static HashMap<String, String> cachedDict = null;

    /**
     * Translates a RU/EN pair into any of the 12 supported PixelGram languages
     * (ru, en, uk, be, kk, uz, az, de, es, fr, pt, tr) using assets/pixelgram_i18n.json.
     */
    public static synchronized String tr(String ru, String en) {
        String l = lang();
        if ("ru".equals(l)) return ru;
        if ("en".equals(l) || en == null || en.isEmpty()) return en;
        if (!l.equals(cachedDictLang) || cachedDict == null) {
            cachedDictLang = l;
            cachedDict = loadAssetDict(l);
        }
        String hit = cachedDict != null ? cachedDict.get(en) : null;
        return (hit != null && !hit.isEmpty()) ? hit : en;
    }

    private static HashMap<String, String> loadAssetDict(String langCode) {
        HashMap<String, String> map = new HashMap<>();
        try {
            if (ApplicationLoader.applicationContext == null) return map;
            try (InputStream is = ApplicationLoader.applicationContext.getAssets().open("pixelgram_i18n.json")) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                JSONObject root = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                JSONObject obj = root.optJSONObject(langCode);
                if (obj != null) {
                    Iterator<String> it = obj.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        String v = obj.optString(k, "");
                        if (!v.isEmpty()) {
                            map.put(k, v);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static String pick(String l,
                               String ru, String en, String uk, String be, String kk, String uz,
                               String az, String de, String es, String fr, String pt, String tr) {
        switch (l) {
            case "ru": return ru;
            case "uk": return uk;
            case "be": return be;
            case "kk": return kk;
            case "uz": return uz;
            case "az": return az;
            case "de": return de;
            case "es": return es;
            case "fr": return fr;
            case "pt": return pt;
            case "tr": return tr;
            default: return en;
        }
    }
}
