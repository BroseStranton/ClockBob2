package com.example.horlogewidget;

import android.content.Context;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Stockage et validation des fontes importées.
 *
 * Les fichiers sont copiés dans le stockage interne privé de l'application
 * (getFilesDir()/fonts) : aucun permission n'est nécessaire, et les fichiers
 * survivent aux redémarrages.
 *
 * Nommage : le nom d'origine du fichier est conservé (nettoyé par une liste
 * blanche de caractères sûrs, inspirée de SafeName.java de ReteClock).
 * En cas de doublon de NOM (mais de contenu différent) : "Nom.ttf", "Nom-2.ttf", etc.
 * La même fonte (même contenu binaire) n'est importée qu'une seule fois.
 *
 * Validation : signature binaire (TrueType, OpenType, collection .ttc) puis
 * essai réel de chargement par Typeface.createFromFile(). Une fonte refusée
 * n'est jamais stockée.
 */
public final class FontStore {

  
    /** SharedPreferences : valeur = nom de fichier stocké, ou "" = fonte système. */
    public static final String PREFS = "clockbob_prefs";
    public static final String KEY_TIME_FONT = "time_font";
    public static final String KEY_DATE_FONT = "date_font";
    /** SharedPreferences : true = champ affiché en gras. */
    public static final String KEY_TIME_BOLD = "time_bold";
    public static final String KEY_DATE_BOLD = "date_bold";
    /** SharedPreferences : true = champ affiché en semi-gras (jamais avec le gras). */
    public static final String KEY_TIME_SEMI = "time_semibold";
    public static final String KEY_DATE_SEMI = "date_semibold";
    /** SharedPreferences : true (par defaut) = fond noir semi-transparent derriere le widget. */
    public static final String KEY_BACKGROUND = "background";
    /** Transparence du fond en % (0 = noir opaque ; pas de 5 ; 100 = pas de fond = case decochee). */
    public static final String KEY_BG_TRANSPARENCY = "bg_transparency";
    public static final int DEFAULT_BG_TRANSPARENCY = 60;

    private static final String DIR_NAME = "fonts";
    private static final String TEMP_NAME = "import.tmp";
    private static final int MAX_STEM_CHARS = 100;
    private static final String FALLBACK_STEM = "font";

    private FontStore() {
    }

    public static File fontsDir(Context context) {
        File dir = new File(context.getFilesDir(), DIR_NAME);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("cannot create " + dir);
        }
        return dir;
    }
    /**
 * Levée quand la fonte importée existe déjà (même contenu binaire).
 * Hérite d'IOException : un appelant qui ne la connaît pas la traite
 * comme une erreur d'import classique.
 */
public static class DuplicateFontException extends IOException {
    /** Nom du fichier déjà stocké ayant le même contenu. */
    public final String existingName;

    public DuplicateFontException(String existingName) {
        super("fonte deja importee : " + existingName);
        this.existingName = existingName;
    }
}
    /** Nettoie un nom venu de l'extérieur vers un simple nom de fichier sûr. */
    public static String sanitiseName(String raw) {
        if (raw == null) {
            return FALLBACK_STEM;
        }
        // Ne garder que la dernière composante, si un chemin a été transmis.
        String name = raw.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1).trim();
        }
        // Liste blanche : lettres de tous alphabets, chiffres, _ - . espace.
        StringBuilder stem = new StringBuilder();
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            extension = name.substring(dot);
            name = name.substring(0, dot);
        }
        for (int i = 0; i < name.length() && stem.length() < MAX_STEM_CHARS; i++) {
            char c = name.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ' ') {
                stem.append(c);
            }
        }
        String cleaned = stem.toString().trim();
        if (cleaned.isEmpty()) {
            cleaned = FALLBACK_STEM;
        }
        return cleaned + extension;
    }

    /** Ce nom se termine-t-il par une extension de fonte acceptée ? */
    public static boolean hasFontExtension(String name) {
        String lower = (name == null) ? "" : name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc");
    }

    /** Premier nom libre : "Nom.ttf", sinon "Nom-2.ttf", "Nom-3.ttf"... */
    private static String availableName(File dir, String name) {
        String stem = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            stem = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int n = 1; n < 1000; n++) {
            String candidate = (n == 1) ? name : stem + "-" + n + ext;
            if (!new File(dir, candidate).exists()) {
                return candidate;
            }
        }
        throw new IllegalStateException("trop de fichiers nommes " + name);
    }
/**
 * Recherche dans le dossier des fontes un fichier de même contenu que
 * candidate (préfiltre sur la taille, puis comparaison SHA-256).
 *
 * @return le nom du fichier déjà stocké, ou null s'il n'y a pas de doublon
 */
private static String findDuplicate(File dir, File candidate) throws IOException {
    byte[] hash = sha256(candidate);
    long size = candidate.length();
    File[] files = dir.listFiles();
    if (files == null) {
        return null;
    }
    for (File f : files) {
        if (!f.isFile() || TEMP_NAME.equals(f.getName()) || f.length() != size) {
            continue;
        }
        if (Arrays.equals(hash, sha256(f))) {
            return f.getName();
        }
    }
    return null;
}

/** Empreinte SHA-256 d'un fichier (lu par blocs, faible empreinte mémoire). */
private static byte[] sha256(File f) throws IOException {
    MessageDigest md;
    try {
        md = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
        throw new IOException("SHA-256 indisponible", e);
    }
    FileInputStream in = new FileInputStream(f);
    try {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
    } finally {
        try {
            in.close();
        } catch (IOException ignored) {
        }
    }
    return md.digest();
}
    /**
     * Signature binaire des 4 premiers octets :
     * 00 01 00 00 = TrueType, "OTTO" = OpenType, "ttcf" = collection, "true" = ancien format.
     */
    static boolean signatureLooksLikeFont(byte[] head) {
        if (head == null || head.length < 4) {
            return false;
        }
        if ((head[0] & 0xFF) == 0 && (head[1] & 0xFF) == 1
                && (head[2] & 0xFF) == 0 && (head[3] & 0xFF) == 0) {
            return true;
        }
       String tag = new String(head, 0, 4, java.nio.charset.StandardCharsets.US_ASCII);
        return tag.equals("OTTO") || tag.equals("ttcf") || tag.equals("true");
    }

    /**
     * Copie le flux dans le stockage interne et vérifie que le contenu est
     * bien une fonte lisible par Android (signature + essai réel de chargement).
     *
     * @param suggestedName nom proposé (vient du sélecteur de fichiers) ;
     *                      doit avoir une extension .ttf / .otf / .ttc
     * @return le nom du fichier effectivement stocké, avec extension
     * @throws IOException              flux illisible ou stockage impossible
     * @throws IllegalArgumentException contenu refusé (pas une fonte lisible)
     */
    public static String importFont(Context context, InputStream in, String suggestedName)
            throws IOException {
        if (in == null) {
            throw new IOException("flux vide");
        }
        String name = sanitiseName(suggestedName);
        if (!hasFontExtension(name)) {
            throw new IllegalArgumentException("extension non acceptee : " + name);
        }
        File dir = fontsDir(context);
        File tmp = new File(dir, TEMP_NAME);
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[8192];
        byte[] head = new byte[4];
        int headFilled = 0;
        final long maxBytes = 30L * 1024 * 1024;   // 30 Mo maximum
        long total = 0;
        boolean tooBig = false;
        boolean failed = true;
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) {
                    tooBig = true;
                    break;
                }
                int take = Math.min(n, 4 - headFilled);
                if (take > 0) {
                    System.arraycopy(buf, 0, head, headFilled, take);
                    headFilled += take;
                }
                out.write(buf, 0, n);
            }
            out.flush();
            failed = false;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
            try {
                out.close();
            } catch (IOException ignored) {
            }
            if (failed || tooBig) {
                tmp.delete();
            }
        }
        if (tooBig) {
            throw new IllegalArgumentException("fichier trop gros");
        }
        if (headFilled < 4 || !signatureLooksLikeFont(head)) {
            tmp.delete();
            throw new IllegalArgumentException("signature non reconnue");
        }
        // Essai réel : c'est l'appareil qui a le dernier mot.
        Typeface test;
        try {
            test = new Typeface.Builder(tmp).build();
        } catch (RuntimeException e) {
            test = null;
        }
        if (test == null) {
            tmp.delete();
            throw new IllegalArgumentException("fonte illisible par Android");
        }

        // Anti-doublon : la même fonte (même contenu binaire) n'est stockée qu'une fois.
        String duplicate = findDuplicate(dir, tmp);
        if (duplicate != null) {
            tmp.delete();
            throw new DuplicateFontException(duplicate);
        }

        String finalName = availableName(dir, name);
        if (!tmp.renameTo(new File(dir, finalName))) {
            tmp.delete();
            throw new IOException("renommmage impossible");
        }
        return finalName;
    }

    /** Noms de fichiers des fontes stockées, triés. */
    public static List<String> listFontNames(Context context) {
        File[] files = fontsDir(context).listFiles();
        List<String> names = new ArrayList<String>();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !TEMP_NAME.equals(f.getName())) {
                    names.add(f.getName());
                }
            }
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** Le fichier d'une fonte stockée, ou null. Ne peut jamais sortir du dossier. */
    public static File fontFile(Context context, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        File dir = fontsDir(context);
        File f = new File(dir, name);
        if (!f.isFile() || !dir.equals(f.getParentFile())) {
            return null;
        }
        return f;
    }

    /** Charge la fonte, ou null si absente/illisible (retombe sur la fonte système). */
    public static Typeface loadFont(Context context, String name) {
        File f = fontFile(context, name);
        if (f == null) {
            return null;
        }
        try {
        return new Typeface.Builder(f).build();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Vrai si la fonte est variable avec un axe de graisse "wght" (table fvar).
     * Android ne permet pas de le savoir de façon fiable : setFontVariationSettings
     * renvoie true même sur une fonte statique. On lit donc l'en-tête du fichier.
     * En cas de doute (fichier illisible), on répond false : gras artificiel.
     */
    public static boolean hasWeightAxis(File f) {
        java.io.RandomAccessFile r = null;
        try {
            r = new java.io.RandomAccessFile(f, "r");
            long base = 0;
            int sig = r.readInt();
            if (sig == 0x74746366) {              // 'ttcf' : collection, on prend la 1re fonte
                r.skipBytes(4);                   // version
                if (r.readInt() < 1) {
                    return false;
                }
                base = r.readInt() & 0xFFFFFFFFL;
                r.seek(base);
                r.readInt();                      // signature de la fonte
            }
            int numTables = r.readUnsignedShort();
            r.skipBytes(6);
            long fvar = -1;
            for (int i = 0; i < numTables; i++) {
                int tag = r.readInt();
                r.skipBytes(4);                   // somme de contrôle
                long offset = r.readInt() & 0xFFFFFFFFL;
                r.skipBytes(4);                   // longueur
                if (tag == 0x66766172) {          // 'fvar'
                    fvar = offset;
                    break;
                }
            }
            if (fvar < 0) {
                return false;                     // pas de table fvar : fonte statique
            }
            r.seek(fvar + 4);
            int axesOffset = r.readUnsignedShort();
            r.skipBytes(2);
            int axisCount = r.readUnsignedShort();
            int axisSize = r.readUnsignedShort();
            if (axisSize < 20 || axisCount > 64) {
                return false;
            }
            for (int i = 0; i < axisCount; i++) {
                r.seek(fvar + axesOffset + (long) i * axisSize);
                if (r.readInt() == 0x77676874) {  // 'wght'
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static void deleteFont(Context context, String name) {
        File f = fontFile(context, name);
        if (f != null) {
            f.delete();
        }
    }

    public static String prefsGet(Context context, String key) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, "");
    }

    public static void prefsPut(Context context, String key, String value) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(key, value).apply();
    }

    public static int prefsGetInt(Context context, String key, int defaultValue) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(key, defaultValue);
    }

    public static void prefsPutInt(Context context, String key, int value) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(key, value).apply();
    }

    public static boolean prefsGetBool(Context context, String key) {
        return prefsGetBool(context, key, false);
    }

    public static boolean prefsGetBool(Context context, String key, boolean defaultValue) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, defaultValue);
    }

    public static void prefsPutBool(Context context, String key, boolean value) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(key, value).apply();
    }
}
