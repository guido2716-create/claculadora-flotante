package cl.buenhogar.calculadora;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FloatingService extends Service {
    private static final String AZUL = "#1F3A5F";
    private static final String VERDE = "#2E7D32";
    private static final String ROJO = "#C62828";
    private static final String GRIS = "#757575";
    private static final String AMARILLO = "#FFC107";

    private static final String[][] PALABRAS = {
            {"un", "1"}, {"uno", "1"}, {"una", "1"}, {"dos", "2"}, {"tres", "3"}, {"cuatro", "4"},
            {"cinco", "5"}, {"seis", "6"}, {"siete", "7"}, {"ocho", "8"}, {"nueve", "9"},
            {"diez", "10"}, {"once", "11"}, {"doce", "12"}, {"trece", "13"}, {"catorce", "14"},
            {"quince", "15"}, {"dieciseis", "16"}, {"diecisiete", "17"}, {"dieciocho", "18"},
            {"diecinueve", "19"}, {"veinte", "20"}, {"treinta", "30"}, {"cuarenta", "40"},
            {"cincuenta", "50"}
    };

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout raiz, panel;
    private TextView burbuja, resultado;
    private GradientDrawable circulo;
    private EditText km, precio;
    private Button botonMic;
    private boolean abierto = false;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private boolean escuchando = false;
    private boolean hablando = false;
    private boolean apagadoPorUsuario = false;
    private final Runnable tareaEscuchar = this::escuchar;
    private AudioManager am;
    private boolean silenciado = false;
    private final Runnable tareaDesilenciar = this::desilenciar;
    private static final int[] FLUJOS = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM};

    // ---- Cuentakilómetros GPS y tiempo ----
    private LocationManager lm;
    private boolean midiendo = false;
    private double metros = 0;
    private Location ultima;
    private long acumuladoMs = 0;
    private long inicioMs = 0;
    private TextView taximetro;
    private Button botonViaje;
    private final Runnable tic = new Runnable() {
        @Override
        public void run() {
            mostrarViaje();
            if (midiendo) h.postDelayed(this, 1000);
        }
    };
    private final LocationListener gps = new LocationListener() {
        @Override public void onLocationChanged(Location l) { nuevaPosicion(l); }
        @Override public void onStatusChanged(String p, int s, Bundle b) { }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        iniciarPrimerPlano();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        crearVista();
        iniciarVoz();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        iniciarPrimerPlano();
        if (!escuchando && !apagadoPorUsuario && tienePermisoMic()) activarMic(true);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (lm != null) {
            try { lm.removeUpdates(gps); } catch (Exception ignored) { }
        }
        desilenciar();
        escuchando = false;
        if (sr != null) {
            try { sr.destroy(); } catch (Exception ignored) { }
            sr = null;
        }
        if (tts != null) {
            try { tts.shutdown(); } catch (Exception ignored) { }
        }
        if (raiz != null) {
            try { wm.removeView(raiz); } catch (Exception ignored) { }
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private boolean tienePermisoMic() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean tienePermisoGps() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------------- Cuentakilómetros GPS ----------------

    private long msViaje() {
        return acumuladoMs + (midiendo ? SystemClock.elapsedRealtime() - inicioMs : 0);
    }

    private static String reloj(long ms) {
        long s = ms / 1000;
        long hh = s / 3600, mm = (s % 3600) / 60, ss = s % 60;
        if (hh > 0) return String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss);
        return String.format(Locale.US, "%02d:%02d", mm, ss);
    }

    private void iniciarViaje() {
        if (midiendo) return;
        if (!tienePermisoGps()) {
            mensaje("Falta permiso de ubicación.\nÁbrelo en la app y dalo.");
            return;
        }
        if (lm == null) lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            mensaje("Activa la ubicación (GPS)\ndel teléfono.");
            return;
        }
        iniciarPrimerPlano();
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps, Looper.getMainLooper());
        } catch (Exception e) {
            mensaje("No pude encender el GPS.\nRevisa el permiso de ubicación.");
            return;
        }
        midiendo = true;
        ultima = null;
        inicioMs = SystemClock.elapsedRealtime();
        h.removeCallbacks(tic);
        h.post(tic);
        actualizarBotonViaje();
    }

    private void pausarViaje() {
        if (!midiendo) return;
        acumuladoMs += SystemClock.elapsedRealtime() - inicioMs;
        midiendo = false;
        ultima = null;
        if (lm != null) {
            try { lm.removeUpdates(gps); } catch (Exception ignored) { }
        }
        h.removeCallbacks(tic);
        mostrarViaje();
        actualizarBotonViaje();
        calcular();
    }

    private void reiniciarViaje() {
        pausarViaje();
        metros = 0;
        acumuladoMs = 0;
        ultima = null;
        mostrarViaje();
        actualizarBotonViaje();
    }

    private void nuevaPosicion(Location l) {
        if (!midiendo || l == null) return;
        if (l.hasAccuracy() && l.getAccuracy() > 35) return;
        if (ultima == null) {
            ultima = l;
            return;
        }
        float d = ultima.distanceTo(l);
        if (d < 5) return;
        long seg = Math.max(1, (l.getElapsedRealtimeNanos() - ultima.getElapsedRealtimeNanos()) / 1000000000L);
        if (d / seg > 60) {
            // salto raro del GPS (más de 216 km/h): no se cuenta
            ultima = l;
            return;
        }
        metros += d;
        ultima = l;
        mostrarViaje();
    }

    private void mostrarViaje() {
        if (taximetro == null) return;
        double k = metros / 1000.0;
        taximetro.setText(String.format(new Locale("es", "CL"), "Viaje GPS: %.2f km  ·  ⏱ %s", k, reloj(msViaje())));
        if (midiendo && burbuja != null) {
            burbuja.setText(String.format(new Locale("es", "CL"), "%.1f\nkm", k));
        }
    }

    private void actualizarBotonViaje() {
        if (botonViaje == null) return;
        if (midiendo) botonViaje.setText("⏸ Pausar");
        else if (msViaje() > 0) botonViaje.setText("▶ Seguir");
        else botonViaje.setText("▶ Iniciar viaje");
    }

    private String resumenViaje() {
        long min = Math.round(msViaje() / 60000.0);
        return String.format(new Locale("es", "CL"), "Viaje: %.1f kilómetros en %d minutos", metros / 1000.0, min);
    }

    private void iniciarPrimerPlano() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("flotante", "Calculadora flotante", NotificationManager.IMPORTANCE_LOW));
            nb = new Notification.Builder(this, "flotante");
        } else {
            nb = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = nb.setContentTitle("Calculadora flotante activa")
                .setContentText("Toca para cambiar el mínimo por km")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        boolean mic = tienePermisoMic();
        boolean ubic = tienePermisoGps();
        try {
            int tipo = 0;
            if (Build.VERSION.SDK_INT >= 34) tipo |= ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            if (Build.VERSION.SDK_INT >= 30 && mic) tipo |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if (Build.VERSION.SDK_INT >= 29 && ubic) tipo |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            if (Build.VERSION.SDK_INT >= 29 && tipo != 0) {
                startForeground(1, n, tipo);
            } else {
                startForeground(1, n);
            }
        } catch (Exception e) {
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(1, n);
                }
            } catch (Exception ignored) { }
        }
    }

    // ---------------- Voz ----------------

    private void iniciarVoz() {
        tts = new TextToSpeech(this, estado -> {
            if (estado == TextToSpeech.SUCCESS) {
                int r = tts.setLanguage(new Locale("es", "CL"));
                if (r < 0) tts.setLanguage(new Locale("es"));
                ttsListo = true;
            }
        });
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { h.post(() -> { hablando = false; escucharDeNuevo(300); }); }
            @Override public void onError(String id) { h.post(() -> { hablando = false; escucharDeNuevo(300); }); }
        });
        if (tienePermisoMic()) activarMic(true); else actualizarMic();
    }

    private void activarMic(boolean on) {
        if (on && !tienePermisoMic()) {
            mensaje("Falta permiso de micrófono.\nÁbrelo en la app y dalo.");
            return;
        }
        if (on && !SpeechRecognizer.isRecognitionAvailable(this)) {
            mensaje("Este teléfono no tiene\nreconocimiento de voz.");
            return;
        }
        escuchando = on;
        h.removeCallbacks(tareaEscuchar);
        if (on) {
            iniciarPrimerPlano();
            escuchar();
        } else {
            if (sr != null) {
                try { sr.cancel(); } catch (Exception ignored) { }
            }
            desilenciar();
        }
        actualizarMic();
    }

    private void actualizarMic() {
        if (botonMic != null) {
            botonMic.setText(escuchando ? "🎤 Micrófono: ENCENDIDO" : "🎤 Micrófono: APAGADO");
        }
        if (circulo != null) {
            circulo.setStroke(dp(4), escuchando ? Color.parseColor(AMARILLO) : Color.WHITE);
        }
    }

    private void mensaje(String texto) {
        if (resultado != null) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(Color.parseColor(GRIS));
            resultado.setBackground(g);
            resultado.setText(texto);
        }
    }

    // Tapa el pitido del reconocedor de voz: silencia los sonidos justo
    // cuando el microfono se reinicia y los devuelve apenas empieza a escuchar.
    private void silenciar() {
        if (am == null) return;
        for (int f : FLUJOS) {
            try { am.adjustStreamVolume(f, AudioManager.ADJUST_MUTE, 0); } catch (Exception ignored) { }
        }
        silenciado = true;
        h.removeCallbacks(tareaDesilenciar);
        h.postDelayed(tareaDesilenciar, 2500);
    }

    private void desilenciar() {
        h.removeCallbacks(tareaDesilenciar);
        if (am == null || !silenciado) return;
        for (int f : FLUJOS) {
            try { am.adjustStreamVolume(f, AudioManager.ADJUST_UNMUTE, 0); } catch (Exception ignored) { }
        }
        silenciado = false;
    }

    private void escucharDeNuevo(long ms) {
        h.removeCallbacks(tareaEscuchar);
        if (escuchando) h.postDelayed(tareaEscuchar, ms);
    }

    private void reiniciarReconocedor() {
        if (sr != null) {
            try { sr.destroy(); } catch (Exception ignored) { }
            sr = null;
        }
    }

    private void escuchar() {
        if (!escuchando || hablando) return;
        try {
            if (sr == null) {
                sr = SpeechRecognizer.createSpeechRecognizer(this);
                sr.setRecognitionListener(oyente);
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL");
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            silenciar();
            sr.startListening(i);
        } catch (Exception e) {
            reiniciarReconocedor();
            escucharDeNuevo(1500);
        }
    }

    private final RecognitionListener oyente = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle b) {
            h.removeCallbacks(tareaDesilenciar);
            h.postDelayed(tareaDesilenciar, 700);
        }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float v) { }
        @Override public void onBufferReceived(byte[] b) { }
        @Override public void onEndOfSpeech() { silenciar(); }
        @Override public void onPartialResults(Bundle b) { }
        @Override public void onEvent(int t, Bundle b) { }

        @Override
        public void onError(int e) {
            if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                escuchando = false;
                actualizarMic();
                mensaje("Falta permiso de micrófono.\nÁbrelo en la app y dalo.");
                return;
            }
            if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) {
                reiniciarReconocedor();
            }
            boolean rapido = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
            escucharDeNuevo(rapido ? 200 : 1500);
        }

        @Override
        public void onResults(Bundle b) {
            procesar(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
            escucharDeNuevo(250);
        }
    };

    private void decir(String texto) {
        if (!ttsListo || tts == null) return;
        hablando = true;
        h.removeCallbacks(tareaEscuchar);
        if (sr != null) {
            try { sr.cancel(); } catch (Exception ignored) { }
        }
        desilenciar();
        tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "resultado");
    }

    private void procesar(ArrayList<String> lista) {
        if (lista == null) return;
        for (String s : lista) {
            String t = s.toLowerCase(new Locale("es"));
            if (!t.contains("viaje")) continue;
            if (t.contains("inici") || t.contains("empez") || t.contains("empiez") || t.contains("comenz")
                    || t.contains("comienz") || t.contains("parti") || t.contains("segui") || t.contains("sigue")) {
                iniciarViaje();
                decir(midiendo ? "Viaje iniciado" : "No pude encender el GPS");
                return;
            }
            if (t.contains("termin") || t.contains("fin") || t.contains("deten") || t.contains("detén")
                    || t.contains("pausa") || t.contains("para")) {
                pausarViaje();
                decir(resumenViaje());
                return;
            }
            if (t.contains("borra") || t.contains("reinicia") || t.contains("nuevo")) {
                reiniciarViaje();
                decir("Viaje en cero");
                return;
            }
            decir(resumenViaje());
            return;
        }
        for (String s : lista) {
            String t = s.toLowerCase(new Locale("es"));
            if (t.contains("apaga") || t.contains("silencio") || t.contains("desactiva") || t.contains("pausa")) {
                apagadoPorUsuario = true;
                activarMic(false);
                decir("Micrófono apagado. Toca la burbuja para encenderlo.");
                return;
            }
        }
        for (String s : lista) {
            String t = s.toLowerCase(new Locale("es"));
            if (t.contains("borra")) {
                km.setText("");
                precio.setText("");
                decir("Borrado");
                return;
            }
        }
        for (String s : lista) {
            double[] r = interpretar(s.toLowerCase(new Locale("es")));
            if (r == null) continue;
            double k = r[0];
            long p = Math.round(r[1]);
            km.setText(k == Math.floor(k) ? String.valueOf((long) k) : String.valueOf(k));
            precio.setText(String.valueOf(p));
            int minimo = getSharedPreferences("ajustes", MODE_PRIVATE).getInt("minimo", 400);
            long porKm = Math.round(p / k);
            boolean ok = porKm >= minimo;
            decir((ok ? "Conviene. " : "No conviene. ") + porKm + " pesos por kilómetro");
            return;
        }
    }

    private static double num(String s) {
        try { return Double.parseDouble(s.replace(',', '.')); } catch (Exception e) { return 0; }
    }

    static double[] interpretar(String entrada) {
        String t = " " + entrada.replace("$", " ").replace("pesos", " ").replace("peso", " ") + " ";
        t = t.replace("í", "i").replace("é", "e").replace("ó", "o").replace("á", "a").replace("ú", "u");
        t = t.replaceAll("lucas?", " mil ");
        t = t.replaceAll("kilometros?", " km ");
        t = t.replaceAll("(\\d)\\s*kms?\\b", "$1 km ");
        t = t.replaceAll("\\bkms?\\b", " km ");
        for (String[] p : PALABRAS) t = t.replaceAll("\\b" + p[0] + "\\b", p[1]);
        t = t.replaceAll("(\\d+) y medio", "$1,5");
        t = t.replaceAll("(\\d+) (coma|punto) (\\d+)", "$1,$3");
        t = t.replaceAll("(\\d)\\.(\\d{3})(?!\\d)", "$1$2");
        t = t.replaceAll("(\\d)\\.(\\d{3})(?!\\d)", "$1$2");
        t = t.replaceAll("(?<!\\d\\s)(?<!\\d)\\bmil\\b", "1 mil");
        Matcher mm = Pattern.compile("(\\d+)\\s*mil\\s+(?:y\\s+)?(\\d{1,3})(?![\\d.,]|\\s*km|\\s*mil)").matcher(t);
        StringBuffer sb = new StringBuffer();
        while (mm.find()) {
            long v = Long.parseLong(mm.group(1)) * 1000 + Long.parseLong(mm.group(2));
            mm.appendReplacement(sb, v + " ");
        }
        mm.appendTail(sb);
        t = sb.toString();

        Double kmVal = null;
        Double precioVal = null;
        int ks = -1, ke = -1;
        Matcher mk = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*km").matcher(t);
        if (mk.find()) {
            kmVal = num(mk.group(1));
            ks = mk.start();
            ke = mk.end();
        }
        List<double[]> otros = new ArrayList<>();
        Matcher mn = Pattern.compile("(\\d+(?:[.,]\\d+)?)(\\s*mil\\b)?").matcher(t);
        while (mn.find()) {
            if (ks >= 0 && mn.start() >= ks && mn.start() < ke) continue;
            double v = num(mn.group(1));
            boolean conMil = mn.group(2) != null;
            if (conMil) v *= 1000;
            otros.add(new double[]{v, conMil ? 1 : 0});
        }
        if (kmVal == null) {
            if (otros.size() < 2) return null;
            double[] a = otros.get(0), b = otros.get(1);
            if (a[1] == 0 && b[1] == 0) return null;
            if (a[1] == 1 && b[1] == 0) {
                kmVal = b[0];
                precioVal = a[0];
            } else {
                kmVal = a[0];
                precioVal = b[0];
            }
        } else {
            if (otros.isEmpty()) return null;
            precioVal = otros.get(0)[0];
        }
        if (precioVal < 100) precioVal *= 1000;
        if (kmVal <= 0 || precioVal <= 0) return null;
        return new double[]{kmVal, precioVal};
    }

    // ---------------- Vista ----------------

    private EditText casilla(String hint, int tipo, int accion) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(tipo);
        e.setImeOptions(accion);
        e.setTextSize(22);
        e.setTextColor(Color.BLACK);
        e.setHintTextColor(Color.GRAY);
        e.setSingleLine(true);
        return e;
    }

    private Button boton(String texto, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(texto);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        return b;
    }

    private void crearVista() {
        raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);

        burbuja = new TextView(this);
        burbuja.setText("$/km");
        burbuja.setTextColor(Color.WHITE);
        burbuja.setTypeface(Typeface.DEFAULT_BOLD);
        burbuja.setTextSize(14);
        burbuja.setGravity(Gravity.CENTER);
        circulo = new GradientDrawable();
        circulo.setShape(GradientDrawable.OVAL);
        circulo.setColor(Color.parseColor(AZUL));
        circulo.setStroke(dp(4), Color.WHITE);
        burbuja.setBackground(circulo);
        raiz.addView(burbuja, new LinearLayout.LayoutParams(dp(64), dp(64)));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.WHITE);
        fondo.setCornerRadius(dp(14));
        fondo.setStroke(dp(1), Color.parseColor("#BBBBBB"));
        panel.setBackground(fondo);

        km = casilla("KM", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, EditorInfo.IME_ACTION_NEXT);
        precio = casilla("PRECIO $", InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_DONE);
        panel.addView(km);
        panel.addView(precio);

        resultado = new TextView(this);
        resultado.setTextSize(17);
        resultado.setTypeface(Typeface.DEFAULT_BOLD);
        resultado.setTextColor(Color.WHITE);
        resultado.setGravity(Gravity.CENTER);
        resultado.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(6);
        panel.addView(resultado, rp);

        botonMic = boton("🎤 Micrófono", v -> {
            boolean on = !escuchando;
            apagadoPorUsuario = !on;
            activarMic(on);
        });
        botonMic.setTextSize(15);
        panel.addView(botonMic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        taximetro = new TextView(this);
        taximetro.setTextSize(16);
        taximetro.setTypeface(Typeface.DEFAULT_BOLD);
        taximetro.setTextColor(Color.parseColor(AZUL));
        taximetro.setGravity(Gravity.CENTER);
        taximetro.setPadding(0, dp(8), 0, dp(2));
        panel.addView(taximetro, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout filaViaje = new LinearLayout(this);
        filaViaje.setOrientation(LinearLayout.HORIZONTAL);
        botonViaje = boton("▶ Iniciar viaje", v -> {
            if (midiendo) pausarViaje(); else iniciarViaje();
        });
        filaViaje.addView(botonViaje, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        filaViaje.addView(boton("A cero", v -> reiniciarViaje()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        filaViaje.addView(boton("Pasar a KM", v -> {
            if (metros > 0) km.setText(String.format(Locale.US, "%.1f", metros / 1000.0));
            precio.requestFocus();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        panel.addView(filaViaje);
        mostrarViaje();
        actualizarBotonViaje();

        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.addView(boton("Borrar", v -> {
            km.setText("");
            precio.setText("");
            km.requestFocus();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fila.addView(boton("Achicar", v -> achicar()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fila.addView(boton("Cerrar", v -> stopSelf()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(fila);

        panel.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(4);
        raiz.addView(panel, pp);

        TextWatcher w = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { calcular(); }
        };
        km.addTextChangedListener(w);
        precio.addTextChangedListener(w);
        calcular();
        actualizarMic();

        int tipo = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                tipo,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(10);
        lp.y = dp(150);

        burbuja.setOnTouchListener(new View.OnTouchListener() {
            int x0, y0;
            float rx, ry;
            boolean movio;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = lp.x; y0 = lp.y; rx = e.getRawX(); ry = e.getRawY(); movio = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - rx);
                        int dy = (int) (e.getRawY() - ry);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) movio = true;
                        if (movio) {
                            lp.x = x0 + dx;
                            lp.y = y0 + dy;
                            wm.updateViewLayout(raiz, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!movio) {
                            if (!escuchando && tienePermisoMic()) {
                                apagadoPorUsuario = false;
                                activarMic(true);
                                decir("Micrófono encendido");
                            } else if (abierto) {
                                achicar();
                            } else {
                                abrir();
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        wm.addView(raiz, lp);
    }

    private void abrir() {
        abierto = true;
        panel.setVisibility(View.VISIBLE);
        lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        wm.updateViewLayout(raiz, lp);
    }

    private void achicar() {
        abierto = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(raiz.getWindowToken(), 0);
        panel.setVisibility(View.GONE);
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        wm.updateViewLayout(raiz, lp);
    }

    private double numero(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    private String miles(long n) {
        return String.format(new Locale("es", "CL"), "%,d", n);
    }

    private void calcular() {
        int minimo = getSharedPreferences("ajustes", MODE_PRIVATE).getInt("minimo", 400);
        double k = numero(km.getText().toString().trim().replace(',', '.'));
        String p = precio.getText().toString().replaceAll("[^0-9]", "");
        double pr = p.isEmpty() || p.length() > 12 ? 0 : Double.parseDouble(p);

        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        if (k > 0 && pr > 0) {
            long porKm = Math.round(pr / k);
            boolean ok = porKm >= minimo;
            String color = ok ? VERDE : ROJO;
            g.setColor(Color.parseColor(color));
            circulo.setColor(Color.parseColor(color));
            burbuja.setText("$" + miles(porKm));
            resultado.setText((ok ? "✔ CONVIENE" : "✘ NO CONVIENE") + "\n$" + miles(porKm) + " por km (mín $" + miles(minimo) + ")");
        } else {
            g.setColor(Color.parseColor(GRIS));
            circulo.setColor(Color.parseColor(AZUL));
            burbuja.setText("$/km");
            resultado.setText("Dicta: \"5 kilómetros a 10 mil\"\nMínimo: $" + miles(minimo) + " por km");
        }
        resultado.setBackground(g);
    }
}
