package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What an app's own name says it is: "Proton VPN" is a tool, "Gulf Bank" is a bank. Whole words of
 * the label and of the package, never a part of a word except for the few endings that name a kind
 * of app ("NordVPN", "Citibank").
 *
 * <p>A <i>telling</i> word names the kind of app by itself. A <i>hint</i> only leans one way:
 * "video" is a player, an editor or a call. An answer is {@link Answer#sure} when the label has a
 * telling word and none that tells of another category; everything else is a guess. The words were
 * picked by how often they are right on Play and F-Droid listings, not by how they sound: "store",
 * "home" and "play" are missing because they are wrong about as often as right.
 */
final class AppDrawerCategoryNames {

    private static final float TELLING = 1f;
    private static final float HINT = 0.5f;
    /** A package's words are the maker's, and often name the maker: they back a label up. */
    private static final float PACKAGE_SHARE = 0.5f;
    private static final float GUESS_FROM = 0.5f;
    /** The longest phrase in {@link #WORDS}, in words. */
    private static final int PHRASE_WORDS = 2;

    /** What the name says. */
    static final class Answer {
        @NonNull final AppDrawerCategory category;
        final boolean sure;
        /** 0..1, for the debug report. */
        final float confidence;

        Answer(@NonNull AppDrawerCategory category, boolean sure, float confidence) {
            this.category = category;
            this.sure = sure;
            this.confidence = confidence;
        }
    }

    private static final class Word {
        @NonNull final AppDrawerCategory category;
        final boolean telling;

        Word(@NonNull AppDrawerCategory category, boolean telling) {
            this.category = category;
            this.telling = telling;
        }
    }

    /** One category's evidence. */
    private static final class Score {
        float points;
        /** Where its last telling word stands in the label, -1 for none: "Remote Camera" is a camera. */
        int toldAt = -1;
    }

    /** Words and two-word phrases, lower case, phrases joined by a space. */
    private static final Map<String, Word> WORDS = new HashMap<>();
    /** Labels that are one plain word: telling alone, too loose inside a longer name. */
    private static final Map<String, AppDrawerCategory> WHOLE_LABELS = new HashMap<>();
    /** Endings that name a kind of app when written together with a brand. */
    private static final String[] ENDINGS = {
        "vpn", "bank", "launcher", "browser", "keyboard", "calculator", "wallpaper", "wallpapers",
        "wallet", "weather", "authenticator", "messenger", "camera",
    };

    static {
        whole(AppDrawerCategory.SOCIAL, "phone", "messages", "messaging", "message", "contacts", "people",
            "téléphone", "telefone", "teléfono", "telefon", "телефон", "mensagens", "mensajes", "nachrichten",
            "сообщения", "contatos", "contactos", "kontakte", "контакты", "الهاتف", "الرسائل", "جهات الاتصال");
        whole(AppDrawerCategory.PERSONALISATION, "themes");
        whole(AppDrawerCategory.UTILITIES, "settings", "files", "file", "internet", "recorder", "store",
            "market", "tips", "security", "tools", "assistant", "downloads",
            "paramètres", "configurações", "ajustes", "einstellungen", "настройки", "الإعدادات",
            "fichiers", "arquivos", "archivos", "dateien", "файлы", "الملفات", "загрузки");
        whole(AppDrawerCategory.PHOTO_VIDEO, "photos", "photo", "album", "albums", "fotos", "фото", "الصور");
        whole(AppDrawerCategory.ENTERTAINMENT, "music", "video", "videos", "video player", "player", "tv",
            "musique", "música", "musik", "музыка", "видео", "الموسيقى", "vidéos", "vídeos");
        whole(AppDrawerCategory.PRODUCTIVITY, "mail", "tasks", "reminders", "docs", "office", "почта");
        whole(AppDrawerCategory.INFORMATION_READING, "books", "library", "search", "livres", "livros", "libros",
            "книги");
        whole(AppDrawerCategory.HEALTH, "health", "santé", "saúde", "salud", "здоровье");
        whole(AppDrawerCategory.GAMES, "games", "jeux", "jogos", "juegos", "игры");

        telling(AppDrawerCategory.UTILITIES,
            // reaching and guarding the phone
            "vpn", "proxy", "wireguard", "firewall", "antivirus", "password", "passwords", "authenticator",
            "2fa", "otp", "totp", "browser", "dns", "adblock", "ad blocker", "app lock", "applock",
            // small tools
            "calculator", "clock", "alarm", "stopwatch", "timer", "weather", "forecast", "flashlight", "torch",
            "battery", "wifi", "wi fi", "bluetooth", "nfc", "usb", "cleaner", "converter", "qr", "barcode",
            "file manager", "files manager", "file explorer", "file transfer", "file sharing", "my files",
            "app manager", "package manager", "app store", "apk", "installer", "uninstaller", "backup",
            "voice recorder", "sound recorder", "screen recorder", "call recorder", "audio recorder",
            "speed test", "speedtest", "device info", "cpu", "root", "adb", "shizuku", "terminal", "ssh", "ftp",
            "remote desktop", "downloader",
            "download manager", "translate", "translator", "clipboard", "screenshot", "notification",
            "notifications", "mirroring", "screen mirroring", "photo recovery", "photo recover", "data recovery",
            "file recovery", "video recovery", "photo vault", "video downloader", "terminal emulator",
            "openvpn", "v2ray", "shadowsocks", "gps test",
            // the same in the app's other languages
            "calculadora", "calculatrice", "rechner", "калькулятор", "الحاسبة", "relógio", "horloge", "reloj", "uhr",
            "часы", "الساعة", "clima", "météo", "tiempo", "wetter", "погода", "الطقس", "navegador", "navigateur", "браузер", "lanterna", "linterna", "фонарик",
            "taschenlampe", "gravador", "grabadora", "dictaphone", "диктофон", "будильник", "переводчик");
        hint(AppDrawerCategory.UTILITIES, "screen", "wi", "scanner", "lock", "vault", "security", "privacy",
            "cast", "tool", "tools", "toolbox", "network", "monitor", "manager", "module", "plugin", "sticker",
            "stickers", "server", "device", "control", "controller", "recovery", "recover", "search", "tunnel",
            "clean", "shield", "droid", "recorder", "files", "file", "phone", "find", "settings");

        telling(AppDrawerCategory.PERSONALISATION, "launcher", "keyboard", "wallpaper", "wallpapers",
            "wallpaper engine", "theme", "themes", "icons", "icon pack", "icons pack", "widget", "widgets", "kwgt",
            "klwp", "ringtone", "ringtones", "lock screen", "lockscreen",
            "teclado", "clavier", "tastatur", "клавиатура", "обои");

        telling(AppDrawerCategory.DEVICES_HOME, "headphones", "earbuds", "headset", "smartwatch", "smart watch",
            "watch face", "watch faces", "wear os", "smart home", "home assistant", "remote control", "remote",
            "smart tv", "printer", "print service", "dashcam", "dash cam", "android auto",
            "auriculares", "écouteurs", "kopfhörer", "наушники", "impressora", "imprimante", "impresora",
            "drucker", "принтер");
        hint(AppDrawerCategory.DEVICES_HOME, "buds");

        telling(AppDrawerCategory.SOCIAL, "messenger", "sms", "dialer", "dating", "caller id", "video call",
            "video calls", "video chat", "live chat", "mastodon", "fediverse", "lemmy", "xmpp", "caller", "мессенджер");
        hint(AppDrawerCategory.SOCIAL, "chat", "messages", "message", "messaging", "meet", "call", "calls",
            "talk", "social", "contacts", "community", "forum", "friends");

        telling(AppDrawerCategory.PRODUCTIVITY, "notes", "notepad", "calendar", "email", "mail", "todo", "to do",
            "tasks", "planner", "spreadsheet", "office", "timetable", "schedule", "agenda", "pdf", "docs",
            "documents", "cloud storage", "reminder", "reminders", "invoice", "whiteboard", "document scanner",
            "pdf scanner", "doc scanner", "text editor", "code editor", "time tracker", "time tracking", "time clock", "flashcards", "learn", "school", "calendário",
            "calendrier", "calendario", "kalender", "календарь", "التقويم", "notas", "notizen", "заметки");
        hint(AppDrawerCategory.PRODUCTIVITY, "note", "work", "teams", "business", "write", "writer",
            "diary", "journal", "habit", "habits", "kids", "project", "meeting", "meetings", "task",
            "document", "speak", "cloud", "jobs", "job");

        telling(AppDrawerCategory.AI, "gpt", "chatgpt", "chatbot", "llm", "ai chat", "chat ai", "ai assistant",
            "ai chatbot");
        hint(AppDrawerCategory.AI, "ai");

        telling(AppDrawerCategory.FINANCE, "bank", "banking", "wallet", "money", "expense", "expenses", "crypto",
            "bitcoin", "stocks", "trading", "budget", "loan", "loans", "finance", "invest", "investing",
            "credit card", "mobile banking", "insurance", "banco", "banque", "банк", "carteira", "кошелек");
        hint(AppDrawerCategory.FINANCE, "pay", "cash", "payments", "credit", "tax", "savings", "exchange",
            "currency", "payment");

        telling(AppDrawerCategory.HEALTH, "fitness", "workout", "workouts", "gym", "yoga", "meditation",
            "pedometer", "step counter", "calorie", "calories", "weight loss", "period tracker", "blood pressure",
            "heart rate", "pregnancy", "medication", "doctor", "pharmacy", "water reminder",
            "drink reminder", "pill reminder", "medication reminder", "bmi calculator", "calorie counter");
        hint(AppDrawerCategory.HEALTH, "health", "fit", "running", "sleep", "weight", "medical", "pill", "bmi",
            "diabetes", "exercise", "training", "drink", "steps", "fasting", "clinic", "wellness", "cycling");

        telling(AppDrawerCategory.SHOPPING_FOOD, "shopping", "recipe", "recipes", "food", "food delivery",
            "grocery", "groceries", "supermarket", "restaurant", "pizza", "burger", "coupons", "cooking");
        hint(AppDrawerCategory.SHOPPING_FOOD, "shop", "delivery", "deals", "fashion", "buy", "coffee", "sell",
            "meal", "marketplace", "cafe");

        telling(AppDrawerCategory.TRAVEL, "navigation", "maps", "gps", "compass", "taxi", "flights", "hotels",
            "flight", "hotel", "travel", "airlines", "airways", "transit", "parking", "trains",
            "mapas", "карты", "الخرائط", "такси");
        hint(AppDrawerCategory.TRAVEL, "map", "trip", "booking", "traffic", "driver", "train", "transport",
            "tickets", "ride", "speedometer", "cab", "radar", "bus", "metro");

        telling(AppDrawerCategory.INFORMATION_READING, "news", "dictionary", "ebook", "ebooks", "bible", "quran",
            "books", "novels", "wikipedia", "rss", "magazine", "encyclopedia", "manga", "comics", "book reader",
            "ebook reader", "epub", "feed reader", "news reader", "notícias", "noticias", "новости", "أخبار",
            "dicionário", "dictionnaire", "diccionario", "словарь", "القرآن", "bíblia", "biblia");
        hint(AppDrawerCategory.INFORMATION_READING, "reader", "read", "book", "prayer", "library", "wiki",
            "stories", "newspaper", "audiobook", "audiobooks", "holy", "reading", "novel");

        telling(AppDrawerCategory.PHOTO_VIDEO, "camera", "gallery", "photo editor", "video editor", "photo",
            "photos", "collage", "selfie", "makeup", "video maker", "photo frames", "movie maker", "gcam",
            "câmera", "cámara", "kamera", "камера", "الكاميرا", "galeria", "galerie", "galería", "галерея",
            "المعرض", "image editor");
        hint(AppDrawerCategory.PHOTO_VIDEO, "beauty", "frames", "effects", "filters", "draw", "drawing",
            "paint", "pic", "image", "images", "picture", "pictures", "sketch");

        telling(AppDrawerCategory.ENTERTAINMENT, "music", "podcast", "podcasts", "radio", "movies", "music player",
            "video player", "media player", "audio player", "mp3", "equalizer", "piano", "guitar", "streaming",
            "karaoke", "guitar tuner", "metronome", "iptv", "drums", "volume booster", "bass booster", "ringtone maker",
            "música", "musique", "музыка", "радио", "synthesizer", "cinema", "dj");
        hint(AppDrawerCategory.ENTERTAINMENT, "player", "video", "videos", "tv", "audio", "sound", "sounds",
            "movie", "tube", "funny", "anime", "tuner", "series", "drama", "song", "songs", "media", "listen",
            "football", "sports", "volume", "bass", "prank");

        telling(AppDrawerCategory.GAMES, "game", "games", "chess", "sudoku", "solitaire", "minesweeper", "puzzle",
            "puzzles", "mahjong", "crossword", "tetris", "checkers", "tic tac", "poker", "ludo", "arcade", "remote play");
        hint(AppDrawerCategory.GAMES, "battle", "racing", "quest", "dungeon", "cards", "gaming", "emulator");
    }

    private AppDrawerCategoryNames() {}

    /** What {@code label} and {@code packageName} say, of the categories {@code list} has; null for nothing. */
    @Nullable
    static Answer read(@NonNull String label, @NonNull String packageName, @NonNull AppDrawerCategoryList list) {
        List<String> words = words(label);
        AppDrawerCategory whole = place(list, WHOLE_LABELS.get(String.join(" ", words)));
        if (whole != null) return new Answer(whole, true, 1f);

        Map<AppDrawerCategory, Score> scores = new LinkedHashMap<>();
        score(words, 1f, true, list, scores);
        score(words(packageName), PACKAGE_SHARE, false, list, scores);

        AppDrawerCategory best = null;
        Score bestScore = null;
        int told = 0;
        for (Map.Entry<AppDrawerCategory, Score> entry : scores.entrySet()) {
            Score score = entry.getValue();
            if (score.toldAt >= 0) told++;
            if (bestScore == null || score.points > bestScore.points
                || score.points == bestScore.points && score.toldAt > bestScore.toldAt) {
                best = entry.getKey();
                bestScore = score;
            }
        }
        if (best == null || bestScore.points < GUESS_FROM) return null;
        return new Answer(best, told == 1 && bestScore.toldAt >= 0, Math.min(1f, bestScore.points / 2f));
    }

    private static void score(@NonNull List<String> words, float share, boolean label,
                              @NonNull AppDrawerCategoryList list, @NonNull Map<AppDrawerCategory, Score> scores) {
        for (int i = 0; i < words.size(); i++) {
            Word word = null;
            int end = i;
            // A phrase says more than its words: "video editor" is neither a player nor a guess.
            for (int length = PHRASE_WORDS; length >= 2 && word == null; length--) {
                if (i + length > words.size()) continue;
                word = WORDS.get(String.join(" ", words.subList(i, i + length)));
                if (word != null) end = i + length - 1;
            }
            if (word == null) word = WORDS.get(words.get(i));
            if (word == null && label) word = byEnding(words.get(i));
            i = end;
            AppDrawerCategory category = word == null ? null : place(list, word.category);
            if (category == null) continue;
            Score score = scores.get(category);
            if (score == null) scores.put(category, score = new Score());
            score.points += share * (word.telling ? TELLING : HINT);
            if (label && word.telling) score.toldAt = i;
        }
    }

    /**
     * Words of a category the phone lacks count for the one that holds its apps. Not AI's: "AI" is in the
     * names of photo, video and chat apps, which stay where their other words put them.
     */
    @Nullable
    private static AppDrawerCategory place(@NonNull AppDrawerCategoryList list, @Nullable AppDrawerCategory category) {
        return AppDrawerCategory.AI.equals(category) && !list.has(category) ? null : list.place(category);
    }

    @Nullable
    private static Word byEnding(@NonNull String word) {
        for (String ending : ENDINGS)
            if (word.length() > ending.length() && word.endsWith(ending)) return WORDS.get(ending);
        return null;
    }

    /**
     * The words of {@code value}, in order and lower case, in any script: letters and digits, cut
     * where a lower-case letter meets a capital ("ProtonVPN", "FileManager"), and where two known
     * words were written together ("videoplayer").
     */
    @NonNull
    static List<String> words(@NonNull String value) {
        List<String> words = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= value.length(); i++) {
            char c = i < value.length() ? value.charAt(i) : ' ';
            boolean inWord = Character.isLetterOrDigit(c) || Character.getType(c) == Character.NON_SPACING_MARK;
            boolean cut = start >= 0 && inWord && Character.isUpperCase(c)
                && (!Character.isUpperCase(value.charAt(i - 1))
                    || i + 1 < value.length() && i - start > 1 && Character.isLowerCase(value.charAt(i + 1)));
            if (start >= 0 && (!inWord || cut)) {
                add(words, value.substring(start, i).toLowerCase(Locale.ROOT));
                start = -1;
            }
            if (inWord && start < 0) start = i;
        }
        return words;
    }

    private static void add(@NonNull List<String> words, @NonNull String word) {
        if (word.length() >= 6 && !WORDS.containsKey(word)) {
            for (int cut = 3; cut <= word.length() - 3; cut++) {
                String first = word.substring(0, cut);
                String second = word.substring(cut);
                if (WORDS.containsKey(first) && WORDS.containsKey(second)) {
                    Collections.addAll(words, first, second);
                    return;
                }
            }
        }
        words.add(word);
    }

    private static void whole(@NonNull AppDrawerCategory category, @NonNull String... labels) {
        for (String label : labels) WHOLE_LABELS.put(label, category);
    }

    private static void telling(@NonNull AppDrawerCategory category, @NonNull String... words) {
        Word word = new Word(category, true);
        for (String text : words) WORDS.put(text, word);
    }

    private static void hint(@NonNull AppDrawerCategory category, @NonNull String... words) {
        Word word = new Word(category, false);
        // A word that tells is never weakened by a later list.
        for (String text : words) WORDS.putIfAbsent(text, word);
    }
}
