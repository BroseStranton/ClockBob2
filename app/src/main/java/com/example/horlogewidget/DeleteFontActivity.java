package com.example.horlogewidget;

import android.app.Activity;
import android.app.AlertDialog;
/** import android.appwidget.AppWidgetManager; */
/** import android.content.ComponentName; */
import android.content.DialogInterface;
/** import android.content.Intent; */
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Liste des fontes installées (FontStore), une par ligne, avec un bouton
 * « Supprimer » au bout de chaque ligne. La confirmation Oui/Non passe par
 * un AlertDialog standard. Après une suppression on reste sur cette fenêtre,
 * pour pouvoir en supprimer d'autres ; « Fermer » referme la fenêtre.
 */
public class DeleteFontActivity extends Activity {

    private Button btnDeleteAll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_delete_font);

        Button btnFermer = (Button) findViewById(R.id.btn_fermer);
        btnFermer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        btnDeleteAll = (Button) findViewById(R.id.btn_delete_all);
        btnDeleteAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeleteAll();
            }
        });

        rebuildList();
    }

    /** Reconstruit la liste depuis FontStore (appelé après chaque suppression). */
    private void rebuildList() {
        LinearLayout list = (LinearLayout) findViewById(R.id.ll_font_list);
        TextView empty = (TextView) findViewById(R.id.tv_empty);
        list.removeAllViews();

        List<String> fonts = FontStore.listFontNames(this);
        btnDeleteAll.setEnabled(!fonts.isEmpty());   // rien a supprimer : bouton grise
        if (fonts.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (final String name : fonts) {
            View row = inflater.inflate(R.layout.item_font_row, list, false);

            TextView tvName = (TextView) row.findViewById(R.id.tv_font_name);
            tvName.setText(displayName(name));

            Button btnDelete = (Button) row.findViewById(R.id.btn_font_delete);
            btnDelete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDelete(name);
                }
            });

            list.addView(row);
        }
    }

    /** Nom affiché : nom du fichier sans extension (même convention que les listes déroulantes). */
    private static String displayName(String storedName) {
        int dot = storedName.lastIndexOf('.');
        return (dot > 0) ? storedName.substring(0, dot) : storedName;
    }

    private void confirmDelete(final String name) {
        new AlertDialog.Builder(this)
                .setTitle(displayName(name))
                .setMessage(R.string.confirm_delete_font)
                .setPositiveButton(R.string.btn_yes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        deleteFont(name);
                    }
                })
                .setNegativeButton(R.string.btn_no, null)
                .show();
    }

    private void confirmDeleteAll() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_delete_all)
                .setMessage(R.string.confirm_delete_all_fonts)
                .setPositiveButton(R.string.btn_yes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        deleteAllFonts();
                    }
                })
                .setNegativeButton(R.string.btn_no, null)
                .show();
    }

    /** Supprime toutes les fontes ; heure et date retombent sur la fonte systeme. */
    private void deleteAllFonts() {
        boolean usedAsTime = !FontStore.prefsGet(this, FontStore.KEY_TIME_FONT).isEmpty();
        boolean usedAsDate = !FontStore.prefsGet(this, FontStore.KEY_DATE_FONT).isEmpty();

        for (String name : FontStore.listFontNames(this)) {
            FontStore.deleteFont(this, name);
        }

        FontStore.prefsPut(this, FontStore.KEY_TIME_FONT, "");
        FontStore.prefsPut(this, FontStore.KEY_DATE_FONT, "");
        if (usedAsTime || usedAsDate) {
            ClockWidgetProvider.pushAll(this);
        }

        rebuildList();
    }

    private void deleteFont(String name) {
        boolean usedAsTime = name.equals(FontStore.prefsGet(this, FontStore.KEY_TIME_FONT));
        boolean usedAsDate = name.equals(FontStore.prefsGet(this, FontStore.KEY_DATE_FONT));

        FontStore.deleteFont(this, name);

        if (usedAsTime) {
            FontStore.prefsPut(this, FontStore.KEY_TIME_FONT, "");
        }
        if (usedAsDate) {
            FontStore.prefsPut(this, FontStore.KEY_DATE_FONT, "");
        }
        if (usedAsTime || usedAsDate) {
            // Redessine le widget tout de suite : il retombera sur la fonte systeme.
            ClockWidgetProvider.pushAll(this);
        }

        rebuildList();
    }
}
