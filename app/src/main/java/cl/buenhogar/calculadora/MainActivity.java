package cl.buenhogar.calculadora;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView estado;
    private EditText minimo;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ajustes", MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);

        TextView titulo = new TextView(this);
        titulo.setText("Calculadora flotante");
        titulo.setTextSize(26);
        titulo.setTextColor(Color.parseColor("#1F3A5F"));
        col.addView(titulo);

        TextView ayuda = new TextView(this);
        ayuda.setText("Una burbuja que queda encima de Uber. Tócala, escribe los km y el precio, y se pone verde si conviene o roja si no.");
        ayuda.setTextSize(16);
        col.addView(ayuda);

        estado = new TextView(this);
        estado.setTextSize(16);
        estado.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(estado);

        TextView lmin = new TextView(this);
        lmin.setText("Mínimo por km ($)");
        lmin.setTextSize(16);
        col.addView(lmin);

        minimo = new EditText(this);
        minimo.setInputType(InputType.TYPE_CLASS_NUMBER);
        minimo.setTextSize(22);
        minimo.setText(String.valueOf(prefs.getInt("minimo", 400)));
        col.addView(minimo);

        col.addView(boton("Guardar mínimo", v -> guardar(true)));
        col.addView(boton("1. Dar permiso para flotar", v -> pedirPermiso()));
        col.addView(boton("2. Mostrar burbuja", v -> mostrar()));
        col.addView(boton("Quitar burbuja", v -> stopService(new Intent(this, FloatingService.class))));

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean ok = puedeFlotar();
        estado.setText(ok ? "✔ Permiso para flotar: activado" : "✘ Falta dar permiso para flotar (botón 1)");
        estado.setTextColor(Color.parseColor(ok ? "#2E7D32" : "#C62828"));
    }

    private Button boton(String texto, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setOnClickListener(l);
        return b;
    }

    private boolean puedeFlotar() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private void guardar(boolean avisar) {
        String s = minimo.getText().toString().replaceAll("[^0-9]", "");
        if (s.isEmpty() || s.length() > 7) return;
        prefs.edit().putInt("minimo", Integer.parseInt(s)).apply();
        if (avisar) Toast.makeText(this, "Mínimo guardado: $" + s + " por km", Toast.LENGTH_SHORT).show();
    }

    private void pedirPermiso() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
    }

    private void mostrar() {
        guardar(false);
        if (!puedeFlotar()) {
            pedirPermiso();
            return;
        }
        Intent i = new Intent(this, FloatingService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        moveTaskToBack(true);
    }
}
