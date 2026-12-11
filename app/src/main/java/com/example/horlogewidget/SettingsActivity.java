package com.example.horlogewidget;

import android.app.Activity;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Écran de paramètres (conforme au mockup) : avertissement, sélection de la
 * fonte de l'heure et de la date (listes déroulantes), import d'une fonte
 * par le sélecteur de fichiers, puis Valider / Réinitialiser / Fontes / Fermer.
 *
 * L'import se fait dès le choix du fichier : le fichier est copié dans le
 * stockage interne et validé immédiatement (FontStore), puis il apparaît
 * dans les deux listes. « Appliquer » enregistre les choix et rafraîchit
 * le widget ; « Par défaut » remet la fonte système partout.
 */
public class SettingsActivity extends Activity {

    private static final int REQUEST_PICK_FONT = 7;

    private Spinner spinnerTime;
    private Spinner spinnerDate;
    private EditText editFileName;
    private CheckBox checkTimeBold;
    private CheckBox checkDateBold;
    private CheckBox checkTimeSemi;
    private CheckBox checkDateSemi;

    /** Correspondance position de la liste -> nom de fichier stocké ("" = système). */
    private List<String> timeValues = new ArrayList<String>();
    private List<String> dateValues = new ArrayList<String>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        spinnerTime = (Spinner) findViewById(R.id.spinner_time_font);
        spinnerDate = (Spinner) findViewById(R.id.spinner_date_font);
        editFileName = (EditText) findViewById(R.id.edit_file_name);

        checkTimeBold = (CheckBox) findViewById(R.id.check_time_bold);
        checkDateBold = (CheckBox) findViewById(R.id.check_date_bold);
        checkTimeSemi = (CheckBox) findViewById(R.id.check_time_semi);
        checkDateSemi = (CheckBox) findViewById(R.id.check_date_semi);
        checkTimeBold.setChecked(FontStore.prefsGetBool(this, FontStore.KEY_TIME_BOLD));
        checkDateBold.setChecked(FontStore.prefsGetBool(this, FontStore.KEY_DATE_BOLD));
        checkTimeSemi.setChecked(FontStore.prefsGetBool(this, FontStore.KEY_TIME_SEMI));
        checkDateSemi.setChecked(FontStore.prefsGetBool(this, FontStore.KEY_DATE_SEMI));
        linkExclusive(checkTimeSemi, checkTimeBold);
        linkExclusive(checkDateSemi, checkDateBold);

        Button btnBrowse = (Button) findViewById(R.id.btn_browse);
        Button btnApply = (Button) findViewById(R.id.btn_apply);
        Button btnReset = (Button) findViewById(R.id.btn_reset);
        Button btnFermer = (Button) findViewById(R.id.btn_fermer);

        btnBrowse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchPicker();
            }
        });
        btnApply.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applySettings();
            }
        });
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetSettings();
            }
        });
        btnFermer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
            
        });

        Button btnFonts = (Button) findViewById(R.id.btn_fonts);
        btnFonts.setOnClickListener(new View.OnClickListener() {
    
            @Override
        public void onClick(View v) {
        startActivity(new android.content.Intent(
                SettingsActivity.this, DeleteFontActivity.class));
    }
});
        reloadSpinners();
    }

    /** Deux cases qui s'excluent : cocher l'une decoche l'autre. */
    private static void linkExclusive(final CheckBox a, final CheckBox b) {
        a.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton v, boolean checked) {
                if (checked) {
                    b.setChecked(false);
                }
            }
        });
        b.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton v, boolean checked) {
                if (checked) {
                    a.setChecked(false);
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Rafraîchit les listes si des fontes ont été supprimées dans DeleteFontActivity.
        reloadSpinners();
    }
    // ---------- Listes déroulantes ----------

    /** Libellé affiché : nom du fichier sans extension. */
    private static String displayName(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return (dot > 0) ? fileName.substring(0, dot) : fileName;
    }

       private void reloadSpinners() {
        reloadSpinners(true);
    }

    /**
     * Reconstruit les deux listes.
     * keepCurrent = true : garde les choix affiches a l'ecran (meme non valides).
     * keepCurrent = false : revient aux valeurs enregistrees.
     */
    private void reloadSpinners(boolean keepCurrent) {
        String wantTime = FontStore.prefsGet(this, FontStore.KEY_TIME_FONT);
        String wantDate = FontStore.prefsGet(this, FontStore.KEY_DATE_FONT);
        if (keepCurrent && spinnerTime.getAdapter() != null) {
            int pt = spinnerTime.getSelectedItemPosition();
            int pd = spinnerDate.getSelectedItemPosition();
            if (pt >= 0 && pt < timeValues.size()) {
                wantTime = timeValues.get(pt);
            }
            if (pd >= 0 && pd < dateValues.size()) {
                wantDate = dateValues.get(pd);
            }
        }

        List<String> stored = FontStore.listFontNames(this);

        timeValues.clear();
        timeValues.add(""); // fonte système
        timeValues.addAll(stored);
        dateValues.clear();
        dateValues.add("");
        dateValues.addAll(stored);

        List<String> labels = new ArrayList<String>();
        labels.add(getString(R.string.entry_default_font));
        for (String s : stored) {
            labels.add(displayName(s));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerTime.setAdapter(adapter);
        spinnerDate.setAdapter(adapter);

        spinnerTime.setSelection(indexOf(timeValues, wantTime));
        spinnerDate.setSelection(indexOf(dateValues, wantDate));
    }

    private static int indexOf(List<String> values, String wanted) {
        for (int i = 0; i < values.size(); i++) {
            if (values.get(i).equals(wanted)) {
                return i;
            }
        }
        return 0;
    }

    // ---------- Sélecteur de fichiers ----------

    private void launchPicker() {
        android.content.Intent intent = new android.content.Intent(
                android.content.Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_PICK_FONT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_PICK_FONT || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }

        final Uri uri = data.getData();
        final String suggested = queryDisplayName(uri);
        final android.content.Context appContext = getApplicationContext();

        // L'import (copie + verification) peut etre long : on le fait en arriere-plan.
        new Thread(new Runnable() {
            @Override
            public void run() {
                String stored = null;
                String existing = null;
                int messageRes;
                InputStream in = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                    stored = FontStore.importFont(appContext, in, suggested);
                    messageRes = R.string.toast_imported;
                } catch (FontStore.DuplicateFontException e) {
                    existing = e.existingName;
                    messageRes = R.string.toast_copied;
                } catch (IllegalArgumentException e) {
                    messageRes = R.string.toast_invalid;
                } catch (IOException e) {
                    messageRes = R.string.toast_error;
                } catch (RuntimeException e) {
                    messageRes = R.string.toast_error;
                } finally {
                    // Rien : FontStore.importFont() ferme deja le flux.
                }

                final boolean imported = (stored != null);
                final String shown = imported ? displayName(stored)
                        : (existing != null ? displayName(existing) : "");
                final String fullName = imported ? stored
                        : (existing != null ? existing : "");
                final int msg = messageRes;
                final boolean ok = imported || existing != null;

                // Retour a l'interface : le champ et les toasts ne peuvent etre
                // touches que depuis le thread de l'interface.
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        editFileName.setText(shown);
                        if (imported) {
                            reloadSpinners();
                        }
                        Toast.makeText(SettingsActivity.this,
                                ok ? getString(msg, fullName) : getString(msg),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    /** Nom d'origine du fichier choisi, lu dans le fournisseur de contenu. */
    private String queryDisplayName(Uri uri) {
        Cursor cursor = getContentResolver().query(uri, null, null, null, null);
        if (cursor == null) {
            return null;
        }
        try {
            int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx);
            }
        } finally {
            cursor.close();
        }
        return null;
    }

    // ---------- Boutons du bas ----------

    private void applySettings() {
        int posTime = spinnerTime.getSelectedItemPosition();
        int posDate = spinnerDate.getSelectedItemPosition();
        // Listes pas encore remplies : rien a appliquer.
        if (posTime < 0 || posDate < 0) {
            return;
        }
        FontStore.prefsPut(this, FontStore.KEY_TIME_FONT, timeValues.get(posTime));
        FontStore.prefsPut(this, FontStore.KEY_DATE_FONT, dateValues.get(posDate));
        FontStore.prefsPutBool(this, FontStore.KEY_TIME_BOLD, checkTimeBold.isChecked());
        FontStore.prefsPutBool(this, FontStore.KEY_DATE_BOLD, checkDateBold.isChecked());
        FontStore.prefsPutBool(this, FontStore.KEY_TIME_SEMI, checkTimeSemi.isChecked());
        FontStore.prefsPutBool(this, FontStore.KEY_DATE_SEMI, checkDateSemi.isChecked());
        ClockWidgetProvider.pushAll(this);
        ClockWidgetProvider.scheduleTick(this);
        Toast.makeText(this, getString(R.string.toast_applied), Toast.LENGTH_SHORT).show();
    }

        private void resetSettings() {
        // Listes pas encore remplies : rien a reinitialiser.
        if (timeValues.isEmpty() || dateValues.isEmpty()) {
            return;
        }
        FontStore.prefsPut(this, FontStore.KEY_TIME_FONT, "");
        FontStore.prefsPut(this, FontStore.KEY_DATE_FONT, "");
        FontStore.prefsPutBool(this, FontStore.KEY_TIME_BOLD, false);
        FontStore.prefsPutBool(this, FontStore.KEY_DATE_BOLD, false);
        FontStore.prefsPutBool(this, FontStore.KEY_TIME_SEMI, false);
        FontStore.prefsPutBool(this, FontStore.KEY_DATE_SEMI, false);
        checkTimeBold.setChecked(false);
        checkDateBold.setChecked(false);
        checkTimeSemi.setChecked(false);
        checkDateSemi.setChecked(false);
        reloadSpinners(false);
        ClockWidgetProvider.pushAll(this);
        ClockWidgetProvider.scheduleTick(this);
        Toast.makeText(this, getString(R.string.toast_applied), Toast.LENGTH_SHORT).show();
    }
}
