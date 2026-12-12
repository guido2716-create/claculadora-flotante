package cl.buenhogar.calculadora;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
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

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private TextView estado, estadoMic, estadoGps;
    private EditText minimo;
    private SharedPreferences prefs;
    private boolean mostrarAlVolver = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ajustes", MODE_PRIVATE);
        pedirPermisos();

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
        ayuda.setText("Una burbuja que queda encima de Uber. Dile \"5 kilómetros a 10 mil\" (o \"10 lucas\") y te responde en voz alta si conviene. También puedes tocarla y escribir los km y el precio. Di \"borrar\" para limpiar y \"apagar\" para apagar el micrófono; para encenderlo, toca la burbuja. Borde amarillo = micrófono escuchando.\n\nCuentakilómetros: en la burbuja toca \"Iniciar viaje\" (o di \"iniciar viaje\") y el GPS cuenta los km y el tiempo. Di \"terminar viaje\" y te dice cuántos km y minutos fueron. \"Pasar a KM\" copia los km medidos a la calculadora.");
        ayuda.setTextSize(16);
        col.addView(ayuda);

        estado = new TextView(this);
        estado.setTextSize(16);
        estado.setPadding(0, pad / 2, 0, 0);
        col.addView(estado);

        estadoMic = new TextView(this);
        estadoMic.setTextSize(16);
        estadoMic.setPadding(0, 0, 0, 0);
        col.addView(estadoMic);

        estadoGps = new TextView(this);
        estadoGps.setTextSize(16);
        estadoGps.setPadding(0, 0, 0, pad / 2);
        col.addView(estadoGps);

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
        col.addView(boton("1. Dar permiso para flotar", v -> pedirPermisoFlotar()));
        col.addView(boton("2. Dar permiso de micrófono", v -> pedirPermisoMic()));
        col.addView(boton("3. Dar permiso de ubicación (GPS)", v -> pedirPermisoGps()));
        col.addView(boton("4. Mostrar burbuja", v -> mostrar()));
        col.addView(boton("Quitar burbuja", v -> stopService(new Intent(this, FloatingService.class))));

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean ok = puedeFlotar();
        estado.setText(ok ? "✔ Permiso para flotar: activado" : "✘ Falta permiso para flotar (botón 1)");
        estado.setTextColor(Color.parseColor(ok ? "#2E7D32" : "#C62828"));
        boolean mic = tieneMic();
        estadoMic.setText(mic ? "✔ Permiso de micrófono: activado" : "✘ Falta permiso de micrófono (botón 2)");
        estadoMic.setTextColor(Color.parseColor(mic ? "#2E7D32" : "#C62828"));
        boolean gps = tieneGps();
        estadoGps.setText(gps ? "✔ Permiso de ubicación (GPS): activado" : "✘ Falta permiso de ubicación (botón 3)");
        estadoGps.setTextColor(Color.parseColor(gps ? "#2E7D32" : "#C62828"));
    }

    private boolean tieneGps() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void pedirPermisoGps() {
        if (tieneGps()) {
            Toast.makeText(this, "La ubicación ya tiene permiso", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                && prefs.getBoolean("gpsPedido", false)) {
            Toast.makeText(this, "Activa Ubicación en Permisos", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        prefs.edit().putBoolean("gpsPedido", true).apply();
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 4);
        }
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

    private boolean tieneMic() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void pedirPermisos() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> p = new ArrayList<>();
        if (!tieneMic()) {
            p.add(Manifest.permission.RECORD_AUDIO);
            prefs.edit().putBoolean("micPedido", true).apply();
        }
        if (!tieneGps()) {
            p.add(Manifest.permission.ACCESS_FINE_LOCATION);
            p.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            prefs.edit().putBoolean("gpsPedido", true).apply();
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            p.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!p.isEmpty()) requestPermissions(p.toArray(new String[0]), 1);
    }

    private void pedirPermisoMic() {
        if (tieneMic()) {
            Toast.makeText(this, "El micrófono ya tiene permiso", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                && prefs.getBoolean("micPedido", false)) {
            Toast.makeText(this, "Activa Micrófono en Permisos", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        prefs.edit().putBoolean("micPedido", true).apply();
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        onResume();
        if (mostrarAlVolver) {
            mostrarAlVolver = false;
            mostrar();
        }
    }

    private void guardar(boolean avisar) {
        String s = minimo.getText().toString().replaceAll("[^0-9]", "");
        if (s.isEmpty() || s.length() > 7) return;
        prefs.edit().putInt("minimo", Integer.parseInt(s)).apply();
        if (avisar) Toast.makeText(this, "Mínimo guardado: $" + s + " por km", Toast.LENGTH_SHORT).show();
    }

    private void pedirPermisoFlotar() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
    }

    private void mostrar() {
        guardar(false);
        if (!puedeFlotar()) {
            pedirPermisoFlotar();
            return;
        }
        if (!tieneMic() && !prefs.getBoolean("micPedido", false) && Build.VERSION.SDK_INT >= 23) {
            prefs.edit().putBoolean("micPedido", true).apply();
            mostrarAlVolver = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 3);
            return;
        }
        Intent i = new Intent(this, FloatingService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        moveTaskToBack(true);
    }
}
