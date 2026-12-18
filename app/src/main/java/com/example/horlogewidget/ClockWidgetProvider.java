package com.example.horlogewidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Provider du widget : heure et date sont rendues ensemble dans UNE bitmap
 * (RemoteViews ne permet pas d'appliquer un Typeface a un TextClock), affichee
 * par un ImageView. La bitmap est sur-echantillonnee (x1,5) pour rester nette.
 *
 * Repartition verticale comme l'ancien layout de ClockStf :
 * heure = 5/7 de la hauteur, date = 2/7. Chaque texte est dessine centre dans
 * sa bande, a la plus grande taille qui tient (largeur et hauteur).
 *
 * Mise a jour chaque minute (AlarmManager, sans reveil) + evenements systeme.
 * Clic sur le widget : horloge systeme (com.android.deskclock).
 */
public class ClockWidgetProvider extends AppWidgetProvider {

    private static final String ACTION_TICK = "com.example.horlogewidget.ACTION_TICK";
    private static final int TICK_REQUEST_CODE = 42;
    private static final int CLICK_REQUEST_CODE = 1;

    private static final int TIME_COLOR = Color.WHITE;
    private static final int DATE_COLOR = Color.WHITE;

    /** Part de la hauteur du widget : heure 5/7, date 2/7 (comme ClockStf). */
    private static final float TIME_BAND = 5f / 7f;

    /** Sur-echantillonnage du rendu, pour la nettete. */
    private static final float OVERSAMPLE = 1.5f;

     private static final String[] JOURS = {"LUN", "MAR", "MER", "JEU", "VEN", "SAM", "DIM"};
    private static final String[] MOIS = {
        "JAN", "F\u00c9V", "MAR", "AVR", "MAI", "JUIN",
        "JUIL", "AO\u00dbT", "SEP", "OCT", "NOV", "D\u00c9C"};

    private static final Map<String, Bitmap> CACHE = new LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > 4;
        }
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        // Rien ici : onReceive() s'occupe deja du dessin et de l'alarme,
        // ce qui evite de dessiner le widget deux fois.
    }

    @Override
    public void onEnabled(Context context) {
        scheduleTick(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancelTick(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        // Redimensionnement : recalculer le rendu.
        pushAll(context);
    }

    @Override

public void onReceive(Context context, Intent intent) {
    super.onReceive(context, intent);
    String action = intent.getAction();
    if (action == null) return;
    boolean ours = ACTION_TICK.equals(action);
    boolean system = AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
            || Intent.ACTION_BOOT_COMPLETED.equals(action)
            || Intent.ACTION_TIME_CHANGED.equals(action)
            || "android.intent.action.TIME_SET".equals(action)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
            || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
            || Intent.ACTION_DATE_CHANGED.equals(action);
    if (ours || system) {
        // D'abord l'alarme suivante : la chaine ne doit jamais se casser,
        // meme si le dessin plante.
        scheduleTick(context);
        try {
            pushAll(context);
        } catch (Exception | OutOfMemoryError e) {
            // On ignore : le prochain tic (dans une minute) reessaiera.
        }
    }
}

    // ---------- Affichage ----------

    static void pushAll(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, ClockWidgetProvider.class));
        pushAll(context, mgr, ids);
    }

    static void pushAll(Context context, AppWidgetManager mgr, int[] ids) {
        if (ids == null || ids.length == 0) {
            return;
        }
        Typeface timeFont = cachedFont(context, FontStore.prefsGet(context, FontStore.KEY_TIME_FONT));
        Typeface dateFont = cachedFont(context, FontStore.prefsGet(context, FontStore.KEY_DATE_FONT));
        int timeWeight = weightOf(context, FontStore.KEY_TIME_BOLD, FontStore.KEY_TIME_SEMI,
                FontStore.prefsGet(context, FontStore.KEY_TIME_FONT));
        int dateWeight = weightOf(context, FontStore.KEY_DATE_BOLD, FontStore.KEY_DATE_SEMI,
                FontStore.prefsGet(context, FontStore.KEY_DATE_FONT));

        boolean showBackground = FontStore.prefsGetBool(context, FontStore.KEY_BACKGROUND, true);
        int transparency = FontStore.prefsGetInt(context, FontStore.KEY_BG_TRANSPARENCY,
                FontStore.DEFAULT_BG_TRANSPARENCY);
        transparency = Math.max(0, Math.min(90, transparency));
        int bgAlpha = Math.round((100 - transparency) * 255f / 100f);   // opacite 0..255

        Date now = new Date();
        Locale locale = Locale.getDefault();
        // L'heure suit le reglage 12 h / 24 h du telephone.
        String timePattern = DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a";
        String timeText = new SimpleDateFormat(timePattern, locale).format(now);
        Calendar cal = Calendar.getInstance();
        // Lundi (DAY_OF_WEEK == 2) doit donner l'index 0 : décalage de 5, modulo 7.
        String dateText = JOURS[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7]
                + " " + cal.get(Calendar.DAY_OF_MONTH)
                + " " + MOIS[cal.get(Calendar.MONTH)];

        float density = context.getResources().getDisplayMetrics().density;

        for (int id : ids) {
                        // Dimensions reelles de CE widget, sur-echantillonnees pour la nettete.
            
            // IPC (~1 Mo) de RemoteViews et la mise a jour echoue silencieusement.
            Bundle opts = mgr.getAppWidgetOptions(id);
            // Telephone en portrait : largeur = MIN_WIDTH, hauteur = MAX_HEIGHT.
            int wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110);
            int hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 48);
            if (wDp <= 0) wDp = 110;
            if (hDp <= 0) hDp = 48;
            float wPx = wDp * density * OVERSAMPLE;
            float hPx = hDp * density * OVERSAMPLE;
            // Une bitmap ARGB_8888 occupe 4 octets par pixel. La limite d'envoi
            // IPC (binder) est d'environ 1 Mo par transaction : on garde une
            // marge et on plafonne la bitmap a ~700 Ko, en conservant les
            // proportions du widget. Au-dela, la mise a jour echouerait.
            float maxBytes = 700f * 1024f;
            float shrink = (float) Math.sqrt(maxBytes / (4f * wPx * hPx));
            if (shrink > 1f) {
                shrink = 1f;
            }
            int w = Math.max(100, (int) (wPx * shrink));
            int h = Math.max(50, (int) (hPx * shrink));

            Bitmap bitmap = render(w, h, timeText, timeFont, timeWeight,
                    dateText, dateFont, dateWeight);

            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_clock);
            views.setImageViewBitmap(R.id.img_clock, bitmap);
            // Fond noir semi-transparent : 0 = aucun fond (widget transparent).
            // Le fond est une image noire opaque a coins arrondis (img_bg) dont on
            // regle l'opacite ; masquee quand la case Arriere-plan est decochee.
            views.setViewVisibility(R.id.img_bg, showBackground ? android.view.View.VISIBLE : android.view.View.GONE);
            views.setInt(R.id.img_bg, "setImageAlpha", bgAlpha);
            views.setOnClickPendingIntent(R.id.widget_root, clockPendingIntent(context));
            mgr.updateAppWidget(id, views);
        }
    }

        /** Polices deja chargees : evite de relire le fichier a chaque minute. */
    private static final Map<String, Typeface> FONT_CACHE = new java.util.HashMap<String, Typeface>();

    private static Typeface cachedFont(Context context, String name) {
        java.io.File f = FontStore.fontFile(context, name);
        if (f == null) {
            return null;  // police systeme
        }
        // La cle change si le fichier est remplace ou modifie.
        String key = name + "|" + f.lastModified() + "|" + f.length();
        synchronized (FONT_CACHE) {
            Typeface cached = FONT_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        Typeface loaded = FontStore.loadFont(context, name);
        if (loaded != null) {
            synchronized (FONT_CACHE) {
                if (FONT_CACHE.size() > 6) {
                    FONT_CACHE.clear();  // evite d'accumuler des polices supprimees
                }
                FONT_CACHE.put(key, loaded);
            }
        }
        return loaded;
    }
    
    /** Clic sur le widget : ouvrir l'horloge systeme, comme ClockStf. */
    private static PendingIntent clockPendingIntent(Context context) {
        Intent intent = context.getPackageManager().getLaunchIntentForPackage("com.android.deskclock");
        if (intent == null) {
            // Horloge systeme introuvable : repli sur l'ecran de parametres.
            intent = new Intent(context, SettingsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return PendingIntent.getActivity(context, CLICK_REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------- Rendu ----------

    /** Heure + date dans une seule bitmap : bande 5/7 pour l'heure, 2/7 pour la date. */
    static Bitmap render(int w, int h, String timeText, Typeface timeFont, int timeWeight,
                         String dateText, Typeface dateFont, int dateWeight) {
        String key = w + "|" + h + "|" + timeText + "|" + dateText + "|"
                + timeFont + "|" + dateFont + "|" + timeWeight + "|" + dateWeight;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        // ARGB_8888 : fond transparent, pour laisser voir le rectangle noir
        // semi-transparent (58 %) defini dans widget_background.xml.
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        int hTime = (int) (h * TIME_BAND);
        drawSafe(canvas, timeText, w, hTime, 0, timeFont, timeWeight, TIME_COLOR);
        drawSafe(canvas, dateText, w, h - hTime, hTime, dateFont, dateWeight, DATE_COLOR);

        synchronized (CACHE) {
            CACHE.put(key, bmp);
        }
        return bmp;
    }

    /**
     * Dessine un champ avec sa graisse. Si le reglage de graisse echoue sur
     * cet appareil, on redessine en graisse normale : le texte s'affiche
     * toujours (un widget vide serait pire qu'un texte non gras).
     */
    private static void drawSafe(Canvas canvas, String text, int w, int bandH, int yOffset,
                                 Typeface tf, int weight, int color) {
        try {
            drawFit(canvas, text, w, bandH, yOffset, textPaint(tf, weight, color));
        } catch (RuntimeException e) {
            drawFit(canvas, text, w, bandH, yOffset, textPaint(tf, WEIGHT_NORMAL, color));
        }
    }

    private static final int WEIGHT_NORMAL = 0;
    private static final int WEIGHT_SEMI = 1;
    private static final int WEIGHT_BOLD = 2;
    /** Gras artificiel : fonte importee sans axe de graisse (style unique). */
    private static final int WEIGHT_BOLD_FAKE = 3;
    /** Semi-gras artificiel : contour fin (moitie du gras artificiel), meme cas. */
    private static final int WEIGHT_SEMI_FAKE = 4;

    /** Fontes importees : a-t-elle un axe de graisse ? (evite de relire le fichier chaque minute) */
    private static final Map<String, Boolean> WEIGHT_AXIS_CACHE = new java.util.HashMap<String, Boolean>();

    private static boolean hasWeightAxis(Context context, String fontName) {
        java.io.File f = FontStore.fontFile(context, fontName);
        if (f == null) {
            return false;
        }
        String key = fontName + "|" + f.lastModified() + "|" + f.length();
        synchronized (WEIGHT_AXIS_CACHE) {
            Boolean cached = WEIGHT_AXIS_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
            if (WEIGHT_AXIS_CACHE.size() > 12) {
                WEIGHT_AXIS_CACHE.clear();
            }
            boolean axis = FontStore.hasWeightAxis(f);
            WEIGHT_AXIS_CACHE.put(key, axis);
            return axis;
        }
    }

    /**
     * Graisse choisie pour un champ (les deux cases ne sont jamais cochees ensemble).
     * Gras sur une fonte importee sans axe "wght" : gras artificiel force.
     */
    private static int weightOf(Context context, String boldKey, String semiKey, String fontName) {
        boolean imported = fontName != null && !fontName.isEmpty()
                && FontStore.fontFile(context, fontName) != null;
        boolean fake = imported && !hasWeightAxis(context, fontName);
        if (FontStore.prefsGetBool(context, boldKey)) {
            return fake ? WEIGHT_BOLD_FAKE : WEIGHT_BOLD;
        }
        if (FontStore.prefsGetBool(context, semiKey)) {
            return fake ? WEIGHT_SEMI_FAKE : WEIGHT_SEMI;
        }
        return WEIGHT_NORMAL;
    }

    /**
     * Pinceau d'un champ. Un pinceau neuf par champ : le reglage de graisse de
     * l'heure ne peut pas deborder sur la date.
     */
    private static Paint textPaint(Typeface tf, int weight, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColor(color);
        if (weight == WEIGHT_NORMAL) {
            p.setTypeface(tf);
        } else if (weight == WEIGHT_SEMI_FAKE) {
            // Fonte a style unique : contour fin ajoute au trait (epaisseur reglee
            // dans drawFit, une fois la taille du texte connue).
            p.setTypeface(tf);
            p.setStyle(Paint.Style.FILL_AND_STROKE);
        } else if (weight == WEIGHT_SEMI) {
            if (tf == null) {
                // Police systeme : sa graisse intermediaire ("medium").
                p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            } else {
                p.setTypeface(tf);
                // Police variable : axe de graisse a 600. Sans axe "wght",
                // le reglage est refuse et le texte reste normal.
                try {
                    p.setFontVariationSettings("'wght' 600");
                } catch (RuntimeException e) {
                    p.setTypeface(tf);
                }
            }
        } else if (tf == null) {
            // Police systeme : Android fournit directement sa version grasse.
            p.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (weight == WEIGHT_BOLD_FAKE) {
            // Fonte a style unique (pas d'axe "wght") : gras artificiel force.
            p.setTypeface(tf);
            p.setFakeBoldText(true);
        } else {
            p.setTypeface(tf);
            // Police variable : on regle son axe de graisse (700 = gras).
            // Sans axe "wght", le reglage est refuse : gras simule par Android.
            boolean ok;
            try {
                ok = p.setFontVariationSettings("'wght' 700");
            } catch (RuntimeException e) {
                p.setTypeface(tf);
                ok = false;
            }
            if (!ok) {
                p.setFakeBoldText(true);
            }
        }
        return p;
    }

    /** Dessine un texte centre dans sa bande, a la plus grande taille qui tient. */
        private static void drawFit(Canvas canvas, String text,
                                int w, int bandH, int yOffset, Paint p) {
        // Chiffres de meme largeur si la police sait le faire (comme TextClock).
        p.setFontFeatureSettings("tnum");
        android.graphics.Rect b = new android.graphics.Rect();

        float size = 200f;
        p.setTextSize(size);

        // Chiffre le plus large de cette police.
        char widest = '0';
        float widestW = 0f;
        for (char c = '0'; c <= '9'; c++) {
            float cw = p.measureText(String.valueOf(c));
            if (cw > widestW) {
                widestW = cw;
                widest = c;
            }
        }

        // Texte de reference : tous les chiffres remplaces par le plus large.
        // Taille et hauteur sont calculees dessus, donc elles ne varient plus
        // d'une minute a l'autre.
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append((c >= '0' && c <= '9') ? widest : c);
        }
        String ref = sb.toString();

        p.getTextBounds(ref, 0, ref.length(), b);
        float tw = Math.max(1, b.width());
        float th = Math.max(1, b.height());

        float scale = Math.min(w * 0.82f / tw, bandH * 0.92f / th);
        size *= scale;
        if (size < 1f) {
            size = 1f;
        }
        p.setTextSize(size);
        if (p.getStyle() == Paint.Style.FILL_AND_STROKE) {
            p.setStrokeWidth(size / 48f);   // semi-gras artificiel : moitie du gras (~size/24)
        }
        p.getTextBounds(ref, 0, ref.length(), b);

        // Largeur d'une case de chiffre a la taille finale.
        float cell = p.measureText(String.valueOf(widest));
        float total = 0f;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            total += (c >= '0' && c <= '9') ? cell : p.measureText(String.valueOf(c));
        }

        float x = (w - total) / 2f;
        float baseline = yOffset + bandH / 2f - (b.top + b.bottom) / 2f;

        // Dessin caractere par caractere : chaque chiffre centre dans sa case.
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String s = String.valueOf(c);
            float cw = p.measureText(s);
            if (c >= '0' && c <= '9') {
                canvas.drawText(s, x + (cell - cw) / 2f, baseline, p);
                x += cell;
            } else {
                canvas.drawText(s, x, baseline, p);
                x += cw;
            }
        }
    }

    // ---------- Compte a rebours d'une minute ----------

    private static PendingIntent tickPendingIntent(Context context) {
        Intent intent = new Intent(context, ClockWidgetProvider.class);
        intent.setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(context, TICK_REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

       /** Y a-t-il au moins un widget horloge pose sur l'ecran d'accueil ? */
    static boolean hasWidgets(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, ClockWidgetProvider.class));
        return ids != null && ids.length > 0;
    }

    /** Programme le prochain tic a la frontiere de la minute suivante. */
    static void scheduleTick(Context context) {
        // Aucun widget : inutile de reveiller l'appli toutes les minutes.
        if (!hasWidgets(context)) {
            cancelTick(context);
            return;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        long delay = 60000 - (System.currentTimeMillis() % 60000);
        long trigger = SystemClock.elapsedRealtime() + delay;
        PendingIntent pi = tickPendingIntent(context);
        try {
            // Alarme exacte (nominalement, une fois par minute).
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, trigger, pi);
        } catch (SecurityException e) {
            // Android a refuse l'alarme exacte : repli reellement approximatif.
            // setWindow() ne demande aucune permission et laisse le systeme
            // decaler le declenchement de quelques minutes si besoin. La chaine
            // d'alarmes continue ainsi de vivre, avec une heure parfois legèrement
            // retardee, ce qui reste preferable a un widget fige.
            am.setWindow(AlarmManager.ELAPSED_REALTIME, trigger, 10 * 60000, pi);
        }
    }

     /** Annule l'alarme de rafraichissement (quand le dernier widget est supprime). */
    static void cancelTick(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        am.cancel(tickPendingIntent(context));
    }
}
